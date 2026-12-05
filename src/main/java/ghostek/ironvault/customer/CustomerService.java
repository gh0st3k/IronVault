package ghostek.ironvault.customer;

import ghostek.ironvault.common.exception.BusinessRuleException;
import ghostek.ironvault.common.exception.DuplicateResourceException;
import ghostek.ironvault.common.exception.InvalidInputException;
import ghostek.ironvault.common.exception.InvalidPatchException;
import ghostek.ironvault.common.exception.ResourceNotFoundException;
import ghostek.ironvault.common.patch.JsonPatch;
import ghostek.ironvault.common.patch.JsonPatchOperation;
import ghostek.ironvault.common.security.AdminAccount;
import ghostek.ironvault.customer.dto.ContactDetails;
import ghostek.ironvault.customer.dto.CustomerRequest;
import ghostek.ironvault.customer.dto.CustomerResponse;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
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
    private final Validator validator;
    private final JsonMapper jsonMapper;
    private final AdminAccount adminAccount;
    private final CustomerAccounts customerAccounts;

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
        // The admin's email is taken too. Same message as for a customer's: the answer does not tell whose it is
        if (adminAccount.hasEmail(email) || customerRepository.existsByEmail(email))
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

    // Returns the entity, not a DTO: other modules (accounts) link to it with @ManyToOne. No access rule here:
    // it is for our own code, which has already decided who may do what
    @Transactional(readOnly = true)
    public Customer getById(Long id) {
        return customerRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Customer " + id + " not found"));
    }

    // For opening an account: the row stays locked FOR SHARE until the caller's transaction ends, so a close
    // of the same customer waits for the new account to be saved, or the opening waits for the close and
    // then sees the customer closed. Without it both could pass their checks at once. The caller must be
    // @Transactional: MANDATORY refuses a call without one, since the lock would be gone when this returns
    @Transactional(propagation = Propagation.MANDATORY)
    public Customer getByIdForShare(Long id) {
        return customerRepository.findByIdForShare(id)
                .orElseThrow(() -> new ResourceNotFoundException("Customer " + id + " not found"));
    }

    // The same customer, for GET /api/customers/{id}: only the customer themselves (the token's subject is the
    // customer id) or an admin. Anyone else gets 403, even for an id that does not exist, so the answer does not
    // tell which ids exist. #id is the parameter, authentication the caller
    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('ADMIN') or #id.toString() == authentication.name")
    public Customer getCustomer(Long id) {
        return getById(id);
    }

    // For login: the email as the customer typed it, normalized like at registration. Optional, because
    // an unknown email is a failed login, not a 404
    @Transactional(readOnly = true)
    public Optional<Customer> findByEmail(String email) {
        return customerRepository.findByEmail(email.trim().toLowerCase(Locale.ROOT));
    }

    // The client picks the page and its size. The order is always by id: a sort chosen by the client
    // could order customers by any column, the password hash included.
    // @PreAuthorize: only an admin sees every customer; anyone else gets 403 before the method runs
    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('ADMIN')")
    public Page<CustomerResponse> listCustomers(Pageable pageable) {
        Pageable byId = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by("id"));
        return customerRepository.findAll(byId).map(CustomerResponse::from);
    }

    // PATCH: the operations run on the customer's contact data as JSON, then the result is read back.
    // The row is locked from the read to the commit, so two patches of one customer run one after the
    // other: a test operation sees the current data and no change overwrites another.
    // Only the customer themselves or an admin, as for reading
    @Transactional
    @PreAuthorize("hasRole('ADMIN') or #id.toString() == authentication.name")
    public void patchContact(Long id, List<JsonPatchOperation> operations) {
        Customer customer = findForUpdate(id);
        if (customer.isClosed()) {
            throw new BusinessRuleException("Customer " + id + " is closed");
        }
        refuseOtherPaths(operations);
        JsonNode current = jsonMapper.valueToTree(ContactDetails.from(customer));
        ContactDetails patched = normalize(readContact(JsonPatch.apply(operations, current)));
        validate(patched);

        // The email is unique. A new one must not belong to another customer or to the admin; an unchanged one
        // needs no query. Two patches racing for the same email are stopped by the UNIQUE constraint (also 409)
        if (!patched.email().equals(customer.getEmail())
                && (adminAccount.hasEmail(patched.email()) || customerRepository.existsByEmail(patched.email()))) {
            throw new DuplicateResourceException("A customer with this email already exists");
        }

        customer.setEmail(patched.email());
        customer.setPhone(patched.phone());
        customer.setAddress(patched.address());
        // No save(): the customer was loaded in this transaction, so Hibernate writes the changes at commit
    }

    // DELETE: closing keeps the row and records when. Idempotent: a closed customer stays closed with its
    // first date. Refused (409) while any account is not closed. Same row lock as patchContact, so a close
    // and a patch of one customer never overlap. Only the customer themselves or an admin
    @Transactional
    @PreAuthorize("hasRole('ADMIN') or #id.toString() == authentication.name")
    public void closeCustomer(Long id) {
        Customer customer = findForUpdate(id);
        if (customer.isClosed()) {
            return;
        }
        // Accounts left open would hold money nobody can reach any more
        if (customerAccounts.hasOpenAccounts(id)) {
            throw new BusinessRuleException("Customer " + id + " still has open accounts");
        }
        customer.setClosedAt(OffsetDateTime.now());
    }

    private Customer findForUpdate(Long id) {
        return customerRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Customer " + id + " not found"));
    }

    // Checked before anything is applied, so the whole patch is refused (422, RFC 5789). A missing
    // operation, or a path that is not a JSON Pointer (none, empty, no leading /), is left to JsonPatch,
    // which answers 400 for it
    private static void refuseOtherPaths(List<JsonPatchOperation> operations) {
        Map<String, String> errors = new TreeMap<>();
        for (JsonPatchOperation operation : operations) {
            if (operation != null && operation.path() != null && operation.path().startsWith("/")
                    && !CONTACT_PATHS.contains(operation.path())) {
                errors.put(operation.path(), "Only /email, /phone and /address can be patched");
            }
        }
        if (!errors.isEmpty()) {
            throw new InvalidPatchException("The patch touches data that cannot be changed", errors);
        }
    }

    // Every value must be a JSON string. Jackson would turn 612345678 or true into text by itself, so the
    // kind is checked on the JSON first. A null or removed value is left to the validation (required)
    private ContactDetails readContact(JsonNode patched) {
        Map<String, String> errors = new TreeMap<>();
        patched.properties().forEach(field -> {
            if (!field.getValue().isString() && !field.getValue().isNull()) {
                errors.put(field.getKey(), "Must be text");
            }
        });
        if (!errors.isEmpty()) {
            throw new InvalidPatchException("The patch gives a field a value of the wrong type", errors);
        }
        return jsonMapper.treeToValue(patched, ContactDetails.class);
    }

    // Same normalization as at registration, done before the checks so " Ana@Example.COM " is accepted
    // as ana@example.com. A blank value becomes null and fails @NotBlank
    private static ContactDetails normalize(ContactDetails contact) {
        String email = trimToNull(contact.email());
        return new ContactDetails(email == null ? null : email.toLowerCase(Locale.ROOT),
                trimToNull(contact.phone()), trimToNull(contact.address()));
    }

    // The rules of ContactDetails on the patched data: a broken one refuses the patch with 422 and the
    // same errors map a 400 has. Two broken rules on one field are joined, as in GlobalExceptionHandler
    private void validate(ContactDetails contact) {
        Map<String, String> errors = new TreeMap<>();
        validator.validate(contact).forEach(violation -> errors.merge(
                violation.getPropertyPath().toString(), violation.getMessage(), (first, second) -> first + "; " + second));
        if (!errors.isEmpty()) {
            throw new InvalidPatchException("The patch would leave the contact data invalid", errors);
        }
    }

    private static String trimToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
