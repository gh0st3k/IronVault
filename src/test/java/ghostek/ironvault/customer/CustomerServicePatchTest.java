package ghostek.ironvault.customer;

import ghostek.ironvault.common.exception.InvalidPatchException;
import ghostek.ironvault.common.exception.ResourceNotFoundException;
import ghostek.ironvault.common.patch.JsonPatchOperation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

// PATCH /api/customers/{id} at service level: the database is a mock, the JSON conversion is the real one
@ExtendWith(MockitoExtension.class)
class CustomerServicePatchTest {

    private static final JsonMapper JSON = new JsonMapper();

    @Mock
    private CustomerRepository customerRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    private CustomerService customerService;
    private Customer ana;

    @BeforeEach
    void setUp() {
        customerService = new CustomerService(customerRepository, passwordEncoder, JSON);
        ana = new Customer();
        ana.setId(1L);
        ana.setEmail("ana@example.com");
        ana.setPhone("600000000");
        ana.setAddress("Rúa Nova 1, Santiago");
    }

    @Test
    void patchContact_replaceEmailAndPhone_storesThemNormalized() {
        when(customerRepository.findById(1L)).thenReturn(Optional.of(ana));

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
        when(customerRepository.findById(1L)).thenReturn(Optional.of(ana));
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

    @Test
    void patchContact_unknownCustomer_throwsNotFound() {
        when(customerRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> customerService.patchContact(99L, operations("""
                [{"op": "replace", "path": "/phone", "value": "611111111"}]
                """)));
    }

    private static List<JsonPatchOperation> operations(String json) {
        return JSON.readValue(json, new TypeReference<>() {
        });
    }
}
