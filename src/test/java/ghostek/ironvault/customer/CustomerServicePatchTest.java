package ghostek.ironvault.customer;

import ghostek.ironvault.common.exception.BusinessRuleException;
import ghostek.ironvault.common.exception.DuplicateResourceException;
import ghostek.ironvault.common.exception.InvalidInputException;
import ghostek.ironvault.common.exception.InvalidPatchException;
import ghostek.ironvault.common.exception.ResourceNotFoundException;
import ghostek.ironvault.common.patch.JsonPatchOperation;
import ghostek.ironvault.common.security.AdminAccount;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// PATCH /api/customers/{id} at service level: the database is a mock, the JSON conversion and the
// validation rules are the real ones
@ExtendWith(MockitoExtension.class)
class CustomerServicePatchTest {

    private static final JsonMapper JSON = new JsonMapper();
    private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();

    @Mock
    private CustomerRepository customerRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private AdminAccount adminAccount;

    @Mock
    private CustomerAccounts customerAccounts;

    private CustomerService customerService;
    private Customer ana;

    @BeforeEach
    void setUp() {
        customerService = new CustomerService(customerRepository, passwordEncoder, VALIDATOR, JSON, adminAccount,
                customerAccounts);
        ana = new Customer();
        ana.setId(1L);
        ana.setEmail("ana@example.com");
        ana.setPhone("600000000");
        ana.setAddress("Rúa Nova 1, Santiago");
    }

    @Test
    void patchContact_replaceEmailAndPhone_storesThemNormalized() {
        when(customerRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(ana));

        customerService.patchContact(1L, operations("""
                [
                  {"op": "replace", "path": "/email", "value": " Ana.Lopez@Example.com "},
                  {"op": "replace", "path": "/phone", "value": " 611111111 "}
                ]
                """));

        assertEquals("ana.lopez@example.com", ana.getEmail());
        assertEquals("611111111", ana.getPhone());
        assertEquals("Rúa Nova 1, Santiago", ana.getAddress());
    }

    // Name, document, birth date and password hash are not contact data: the whole patch is refused, even
    // its valid operations, and the error says which path was wrong
    @ParameterizedTest
    @CsvSource({"replace, /firstName", "add, /passwordHash", "remove, /birthDate", "test, /documentNumber",
            "add, /email/alias"})
    void patchContact_pathOutsideTheContactData_refusesTheWholePatch(String op, String path) {
        when(customerRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(ana));
        List<JsonPatchOperation> patch = operations("""
                [
                  {"op": "replace", "path": "/phone", "value": "611111111"},
                  {"op": "%s", "path": "%s", "value": "x"}
                ]
                """.formatted(op, path));

        InvalidPatchException e = assertThrows(InvalidPatchException.class,
                () -> customerService.patchContact(1L, patch));

        assertEquals(Map.of(path, "Only /email, /phone and /address can be patched"),
                e.getBody().getProperties().get("errors"));
        assertEquals("600000000", ana.getPhone());
    }

    // An empty path or one without the leading / is not a JSON Pointer: a malformed patch (400), not a
    // well formed one that touches the wrong data (422)
    @ParameterizedTest
    @ValueSource(strings = {"", "email"})
    void patchContact_malformedPath_isTheClientsMistake(String path) {
        when(customerRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(ana));

        assertThrows(InvalidInputException.class, () -> customerService.patchContact(1L, operations("""
                [{"op": "replace", "path": "%s", "value": "x"}]
                """.formatted(path))));
    }

    // The result follows the same rules as a registration; if it breaks one, nothing changes
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            {"op": "replace", "path": "/email", "value": "not-an-email"}       | email   | Please provide a valid email address
            {"op": "remove", "path": "/phone"}                                 | phone   | Phone number is required
            {"op": "replace", "path": "/address", "value": "   "}              | address | Address is required
            {"op": "replace", "path": "/address", "value": {"street": "Nova"}} | address | Must be text
            {"op": "replace", "path": "/phone", "value": 612345678}            | phone   | Must be text
            {"op": "replace", "path": "/address", "value": true}               | address | Must be text
            """)
    void patchContact_resultBreaksARule_isRefusedWithTheErrors(String operation, String field, String message) {
        when(customerRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(ana));

        InvalidPatchException e = assertThrows(InvalidPatchException.class,
                () -> customerService.patchContact(1L, operations("[" + operation + "]")));

        assertEquals(Map.of(field, message), e.getBody().getProperties().get("errors"));
        assertEquals("ana@example.com", ana.getEmail());
        assertEquals("600000000", ana.getPhone());
    }

    @Test
    void patchContact_emailOfAnotherCustomer_throwsConflict() {
        when(customerRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(ana));
        when(customerRepository.existsByEmail("bea@example.com")).thenReturn(true);

        assertThrows(DuplicateResourceException.class, () -> customerService.patchContact(1L, operations("""
                [{"op": "replace", "path": "/email", "value": "Bea@example.com"}]
                """)));
        assertEquals("ana@example.com", ana.getEmail());
    }

    // The admin's email cannot become a customer's either, with the same answer as a taken one
    @Test
    void patchContact_adminEmail_throwsConflict() {
        when(customerRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(ana));
        when(adminAccount.hasEmail("admin@ironvault.example")).thenReturn(true);

        assertThrows(DuplicateResourceException.class, () -> customerService.patchContact(1L, operations("""
                [{"op": "replace", "path": "/email", "value": "admin@ironvault.example"}]
                """)));
        assertEquals("ana@example.com", ana.getEmail());
    }

    // Her own email, written in capitals, is still hers: no query, no conflict
    @Test
    void patchContact_sameEmailInCapitals_doesNotLookForDuplicates() {
        when(customerRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(ana));

        customerService.patchContact(1L, operations("""
                [{"op": "replace", "path": "/email", "value": "ANA@example.com"}]
                """));

        verify(customerRepository, never()).existsByEmail(anyString());
        assertEquals("ana@example.com", ana.getEmail());
    }

    // A closed customer is kept as a record, not as someone whose data still changes
    @Test
    void patchContact_closedCustomer_throwsConflict() {
        ana.setClosedAt(OffsetDateTime.parse("2026-11-30T10:00:00+01:00"));
        when(customerRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(ana));

        BusinessRuleException e = assertThrows(BusinessRuleException.class,
                () -> customerService.patchContact(1L, operations("""
                        [{"op": "replace", "path": "/phone", "value": "611111111"}]
                        """)));

        assertEquals("Customer 1 is closed", e.getMessage());
        assertEquals("600000000", ana.getPhone());
    }

    @Test
    void patchContact_unknownCustomer_throwsNotFound() {
        when(customerRepository.findByIdForUpdate(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> customerService.patchContact(99L, operations("""
                [{"op": "replace", "path": "/phone", "value": "611111111"}]
                """)));
    }

    private static List<JsonPatchOperation> operations(String json) {
        return JSON.readValue(json, new TypeReference<>() {
        });
    }
}
