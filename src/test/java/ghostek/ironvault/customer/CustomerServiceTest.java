package ghostek.ironvault.customer;

import ghostek.ironvault.common.exception.BusinessRuleException;
import ghostek.ironvault.common.exception.DuplicateResourceException;
import ghostek.ironvault.common.exception.InvalidInputException;
import ghostek.ironvault.common.exception.ResourceNotFoundException;
import ghostek.ironvault.common.security.AdminAccount;
import ghostek.ironvault.customer.dto.CustomerRequest;
import ghostek.ironvault.customer.dto.CustomerResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// Mockito stands in for the repository and the encoder, so only the service's own logic runs: no Spring, no database
@ExtendWith(MockitoExtension.class)
class CustomerServiceTest {

    @Mock
    private CustomerRepository customerRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    // Answers false to hasEmail unless a test says otherwise
    @Mock
    private AdminAccount adminAccount;

    // Answers false to hasOpenAccounts unless a test says otherwise
    @Mock
    private CustomerAccounts customerAccounts;

    // Builds the real service through its constructor, passing the mocks
    @InjectMocks
    private CustomerService customerService;

    @Test
    void registerCustomer_validRequest_savesNormalizedDataAndTheHash() {
        when(passwordEncoder.encode("Secret123!")).thenReturn("argon2-hash");
        // save gives back what it receives, like the real one apart from the id
        when(customerRepository.save(any(Customer.class))).thenAnswer(call -> call.getArgument(0));

        CustomerResponse response = customerService.registerCustomer(validRequest());

        // The captor catches the Customer the service built, so we can look inside it
        ArgumentCaptor<Customer> saved = ArgumentCaptor.forClass(Customer.class);
        verify(customerRepository).save(saved.capture());
        Customer customer = saved.getValue();
        assertEquals("12345678Z", customer.getDocumentNumber());
        assertEquals("ES", customer.getDocumentCountry());
        assertEquals("ana@example.com", customer.getEmail());
        assertEquals("argon2-hash", customer.getPasswordHash());
        assertEquals("Ana", customer.getFirstName());
        assertNull(customer.getSecondSurname());
        assertEquals("Ana", response.firstName());
    }

    // Wrong input is rejected before any query and before the hash, which is slow on purpose
    @Test
    void registerCustomer_passwordsDoNotMatch_throwsWithoutTouchingTheDatabase() {
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> customerService.registerCustomer(request("Other123!", LocalDate.of(1990, 5, 17))));

        assertEquals("Passwords do not match", e.getMessage());
        verifyNoInteractions(customerRepository, passwordEncoder);
    }

    @Test
    void registerCustomer_under18_throwsWithoutTouchingTheDatabase() {
        LocalDate turns18Tomorrow = LocalDate.now().minusYears(18).plusDays(1);

        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> customerService.registerCustomer(request("Secret123!", turns18Tomorrow)));

        assertEquals("Customers must be at least 18 years old", e.getMessage());
        verifyNoInteractions(customerRepository, passwordEncoder);
    }

    // The stubs use the normalized values: with strict stubs, a lookup with the raw input would fail the test
    @Test
    void registerCustomer_documentAlreadyRegistered_throwsWithoutHashingOrSaving() {
        when(customerRepository.existsByDocumentTypeAndDocumentCountryAndDocumentNumber(DocumentType.DNI, "ES", "12345678Z"))
                .thenReturn(true);

        assertThrows(DuplicateResourceException.class, () -> customerService.registerCustomer(validRequest()));

        verify(customerRepository, never()).save(any());
        verifyNoInteractions(passwordEncoder);
    }

    @Test
    void registerCustomer_emailAlreadyRegistered_throwsWithoutHashingOrSaving() {
        when(customerRepository.existsByEmail("ana@example.com")).thenReturn(true);

        assertThrows(DuplicateResourceException.class, () -> customerService.registerCustomer(validRequest()));

        verify(customerRepository, never()).save(any());
        verifyNoInteractions(passwordEncoder);
    }

    // The admin's email is taken like a customer's, with the same answer: nobody learns it is the admin's
    @Test
    void registerCustomer_adminEmail_throwsWithoutHashingOrSaving() {
        when(adminAccount.hasEmail("ana@example.com")).thenReturn(true);

        assertThrows(DuplicateResourceException.class, () -> customerService.registerCustomer(validRequest()));

        verify(customerRepository, never()).save(any());
        verifyNoInteractions(passwordEncoder);
    }

    // getById is the contract accounts rely on: the entity itself, or a 404
    @Test
    void getById_existingCustomer_returnsTheEntity() {
        Customer customer = new Customer();
        when(customerRepository.findById(7L)).thenReturn(Optional.of(customer));

        assertSame(customer, customerService.getById(7L));
    }

    @Test
    void getById_missingCustomer_throwsNotFound() {
        when(customerRepository.findById(7L)).thenReturn(Optional.empty());

        ResourceNotFoundException e = assertThrows(ResourceNotFoundException.class, () -> customerService.getById(7L));
        assertEquals("Customer 7 not found", e.getMessage());
    }

    // The client chooses the page and its size, never the order
    @Test
    void listCustomers_sortAskedByTheClient_queriesThatPageOrderedById() {
        when(customerRepository.findAll(any(Pageable.class))).thenReturn(Page.empty());

        customerService.listCustomers(PageRequest.of(2, 10, Sort.by("passwordHash")));

        verify(customerRepository).findAll(PageRequest.of(2, 10, Sort.by("id")));
    }

    @Test
    void listCustomers_mapsEachCustomerToItsPublicFields() {
        Customer ana = new Customer();
        ana.setId(1L);
        ana.setFirstName("Ana");
        ana.setPasswordHash("$argon2id$fake");
        when(customerRepository.findAll(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(ana), PageRequest.of(0, 20, Sort.by("id")), 1));

        Page<CustomerResponse> page = customerService.listCustomers(PageRequest.of(0, 20));

        assertEquals(List.of(new CustomerResponse(1L, "Ana", null)), page.getContent());
        assertEquals(1, page.getTotalElements());
    }

    // Login looks the customer up by the email as it was typed: same normalization as at registration
    @Test
    void findByEmail_typedWithCapitalsAndSpaces_findsTheCustomer() {
        Customer ana = new Customer();
        when(customerRepository.findByEmail("ana@example.com")).thenReturn(Optional.of(ana));

        assertSame(ana, customerService.findByEmail(" Ana@Example.COM ").orElseThrow());
    }

    @Test
    void findByEmail_unknownEmail_isEmpty() {
        when(customerRepository.findByEmail("nobody@example.com")).thenReturn(Optional.empty());

        assertTrue(customerService.findByEmail("nobody@example.com").isEmpty());
    }

    @Test
    void closeCustomer_activeCustomer_recordsWhenItWasClosed() {
        Customer ana = new Customer();
        when(customerRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(ana));
        OffsetDateTime before = OffsetDateTime.now();

        customerService.closeCustomer(1L);

        assertNotNull(ana.getClosedAt());
        assertFalse(ana.getClosedAt().isBefore(before));
    }

    @Test
    void closeCustomer_withOpenAccounts_isRefusedAndStaysOpen() {
        Customer ana = new Customer();
        when(customerRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(ana));
        when(customerAccounts.hasOpenAccounts(1L)).thenReturn(true);

        BusinessRuleException refused = assertThrows(BusinessRuleException.class,
                () -> customerService.closeCustomer(1L));

        assertEquals("Customer 1 still has open accounts", refused.getMessage());
        assertNull(ana.getClosedAt());
    }

    // DELETE is idempotent: closing a closed customer changes nothing and keeps the first date
    @Test
    void closeCustomer_alreadyClosed_keepsTheFirstDate() {
        OffsetDateTime firstClose = OffsetDateTime.parse("2026-11-30T10:00:00+01:00");
        Customer ana = new Customer();
        ana.setClosedAt(firstClose);
        when(customerRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(ana));

        customerService.closeCustomer(1L);

        assertEquals(firstClose, ana.getClosedAt());
        verifyNoInteractions(customerAccounts);
    }

    @Test
    void closeCustomer_unknownCustomer_throwsNotFound() {
        when(customerRepository.findByIdForUpdate(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> customerService.closeCustomer(99L));
    }

    private static CustomerRequest validRequest() {
        return request("Secret123!", LocalDate.of(1990, 5, 17));
    }

    // A valid adult registration, typed the careless way a client might: spaces, lowercase, a blank second surname
    private static CustomerRequest request(String confirmPassword, LocalDate birthDate) {
        return new CustomerRequest(DocumentType.DNI, " es ", "12345678-z", "Secret123!", confirmPassword,
                " Ana ", " García ", "  ", " Ana@Example.COM ", " 600123123 ", " Rúa do Vilar 1 ", birthDate);
    }
}
