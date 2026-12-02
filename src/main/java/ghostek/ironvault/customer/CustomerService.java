package ghostek.ironvault.customer;

import ghostek.ironvault.common.exception.DuplicateResourceException;
import ghostek.ironvault.common.exception.InvalidInputException;
import ghostek.ironvault.common.exception.InvalidPatchException;
import ghostek.ironvault.common.exception.ResourceNotFoundException;
import ghostek.ironvault.common.patch.JsonPatch;
import ghostek.ironvault.common.patch.JsonPatchOperation;
import ghostek.ironvault.customer.dto.ContactDetails;
import ghostek.ironvault.customer.dto.CustomerRequest;
import ghostek.ironvault.customer.dto.CustomerResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

@Service
@RequiredArgsConstructor
public class CustomerService {

    private static final int MINIMUM_AGE = 18;

    // The only paths a PATCH may touch. Name, document and birth date identify the customer and stay
    private static final Set<String> CONTACT_PATHS = Set.of("/email", "/phone", "/address");

    private final CustomerRepository customerRepository;
    private final PasswordEncoder passwordEncoder;
    private final JsonMapper jsonMapper;

    // Both checks and the insert run in one database transaction: all or nothing
    @Transactional
    public CustomerResponse registerCustomer(CustomerRequest request){
        // Normalize
        String documentNumber = DocumentValidator.normalize(request.documentNumber());
        String documentCountry= request.documentCountry().trim().toUpperCase(Locale.ROOT);
        String email = request.email().trim().toLowerCase(Locale.ROOT);

        // Format of the document
        DocumentValidator.validate(request.documentType(), documentCountry, documentNumber);

        // Password confirmation
        if (!request.password().equals(request.confirmPassword()))
            throw new InvalidInputException("Passwords do not match");

        // A bank only takes adults: 18 or older on the day they register
        if (request.birthDate().plusYears(MINIMUM_AGE).isAfter(LocalDate.now()))
            throw new InvalidInputException("Customers must be at least 18 years old");

        // Uniqueness (db)
        if (customerRepository.existsByDocumentTypeAndDocumentCountryAndDocumentNumber(
                request.documentType(), documentCountry, documentNumber))
            throw new DuplicateResourceException("A customer with this document already exists");
        if (customerRepository.existsByEmail(email))
            throw new DuplicateResourceException("A customer with this email already exists");

        // Build, hash (slow, so last), save
        Customer customer = new Customer();
        customer.setDocumentType(request.documentType());
        customer.setDocumentCountry(documentCountry);
        customer.setDocumentNumber(documentNumber);
        customer.setEmail(email);
        customer.setPasswordHash(passwordEncoder.encode(request.password()));
        customer.setFirstName(request.firstName().trim());
        customer.setFirstSurname(request.firstSurname().trim());
        customer.setSecondSurname(trimToNull(request.secondSurname()));
        customer.setPhone(request.phone().trim());
        customer.setAddress(request.address().trim());
        customer.setBirthDate(request.birthDate());
        // createdAt is set by @CreationTimestamp on the entity

        Customer saved = customerRepository.save(customer);
        return CustomerResponse.from(saved);
    }

    // Returns the entity, not a DTO: other modules (accounts) link to it with @ManyToOne
    @Transactional(readOnly = true)
    public Customer getById(Long id) {
        return customerRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Customer " + id + " not found"));
    }

    // The client picks the page and its size. The order is always by id: a sort chosen by the client
    // could order customers by any column, the password hash included
    @Transactional(readOnly = true)
    public Page<CustomerResponse> listCustomers(Pageable pageable) {
        Pageable byId = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by("id"));
        return customerRepository.findAll(byId).map(CustomerResponse::from);
    }

    // PATCH: the operations run on the customer's contact data as JSON, then the result is read back.
    // Read, patch and write happen in one transaction, so nobody changes the customer in between
    @Transactional
    public void patchContact(Long id, List<JsonPatchOperation> operations) {
        Customer customer = getById(id);
        refuseOtherPaths(operations);
        JsonNode current = jsonMapper.valueToTree(ContactDetails.from(customer));
        ContactDetails patched = jsonMapper.treeToValue(JsonPatch.apply(operations, current), ContactDetails.class);

        // Same normalization as at registration
        customer.setEmail(patched.email().trim().toLowerCase(Locale.ROOT));
        customer.setPhone(patched.phone().trim());
        customer.setAddress(patched.address().trim());
        // No save(): the customer was loaded in this transaction, so Hibernate writes the changes at commit
    }

    // Checked before anything is applied, so the whole patch is refused (422, RFC 5789). A missing
    // operation or path is left to JsonPatch, which answers 400 for it
    private static void refuseOtherPaths(List<JsonPatchOperation> operations) {
        Map<String, String> errors = new TreeMap<>();
        for (JsonPatchOperation operation : operations) {
            if (operation != null && operation.path() != null && !CONTACT_PATHS.contains(operation.path())) {
                errors.put(operation.path(), "Only /email, /phone and /address can be patched");
            }
        }
        if (!errors.isEmpty()) {
            throw new InvalidPatchException("The patch touches data that cannot be changed", errors);
        }
    }

    private static String trimToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
