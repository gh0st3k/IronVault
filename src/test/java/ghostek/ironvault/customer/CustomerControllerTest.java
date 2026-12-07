package ghostek.ironvault.customer;

import ghostek.ironvault.common.exception.ResourceNotFoundException;
import ghostek.ironvault.common.patch.JsonPatchOperation;
import ghostek.ironvault.common.patch.JsonPatchOperationType;
import ghostek.ironvault.common.security.SecurityConfig;
import ghostek.ironvault.customer.dto.CustomerResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.node.StringNode;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Only the web layer starts (controller, JSON, validation, error handler); the service is a Mockito mock,
// so these tests check what the controller decides without a database
@WebMvcTest(CustomerController.class)
// SecurityConfig is a plain @Configuration, which the slice does not load on its own
@Import(SecurityConfig.class)
class CustomerControllerTest {

    private static final String VALID_BODY = """
            {
              "documentType": "DNI",
              "documentCountry": "ES",
              "documentNumber": "12345678Z",
              "password": "CorrectHorse42!",
              "confirmPassword": "CorrectHorse42!",
              "firstName": "Ana",
              "firstSurname": "García",
              "email": "ana@example.com",
              "phone": "600000000",
              "address": "Rúa do Vilar 1",
              "birthDate": "1990-05-17"
            }
            """;

    @Autowired
    private MockMvc mockMvc;

    // Puts a mock in the Spring context in place of the real CustomerService
    @MockitoBean
    private CustomerService customerService;

    // Registration goes through CustomerRegistration, which also gives the welcome credit
    @MockitoBean
    private CustomerRegistration customerRegistration;

    @Test
    void createCustomer_validBody_returns201WithLocationOfTheNewId() throws Exception {
        when(customerRegistration.register(any())).thenReturn(new CustomerResponse(7L, "Ana", null));

        mockMvc.perform(post("/api/customers").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/customers/7"))
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.firstName").value("Ana"));
    }

    // A rejected body must never reach the service: no query, no Argon2 hash
    @Test
    void createCustomer_blankFirstName_returns400AndNeverCallsTheService() throws Exception {
        String body = VALID_BODY.replace("\"firstName\": \"Ana\"", "\"firstName\": \" \"");

        mockMvc.perform(post("/api/customers").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.firstName").value("First name is required"));

        verify(customerRegistration, never()).register(any());
    }

    // Broken JSON and an unknown document type fail while Jackson reads the body, before @Valid even runs
    @ParameterizedTest
    @ValueSource(strings = {"{\"documentType\": ", "{\"documentType\": \"LICENSE\"}"})
    void createCustomer_unreadableBody_returns400ProblemAndNeverCallsTheService(String body) throws Exception {
        mockMvc.perform(post("/api/customers").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));

        verify(customerRegistration, never()).register(any());
    }

    // GET by id is only for the customer themselves or an admin: it shows the whole record, for the profile
    // page, but never the password hash
    @Test
    void getCustomer_existing_returns200WithTheRecordButNeverTheHash() throws Exception {
        Customer customer = new Customer();
        customer.setId(7L);
        customer.setDocumentType(DocumentType.DNI);
        customer.setDocumentCountry("ES");
        customer.setDocumentNumber("12345678Z");
        customer.setFirstName("Ana");
        customer.setFirstSurname("García");
        customer.setSecondSurname("López");
        customer.setBirthDate(LocalDate.of(1990, 5, 17));
        customer.setEmail("ana@example.com");
        customer.setPhone("600000000");
        customer.setAddress("Rúa do Vilar 1");
        customer.setPasswordHash("$argon2id$fake");
        when(customerService.getCustomer(7L)).thenReturn(customer);

        mockMvc.perform(get("/api/customers/7").with(asCustomer(7L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.documentType").value("DNI"))
                .andExpect(jsonPath("$.documentCountry").value("ES"))
                .andExpect(jsonPath("$.documentNumber").value("12345678Z"))
                .andExpect(jsonPath("$.firstName").value("Ana"))
                .andExpect(jsonPath("$.firstSurname").value("García"))
                .andExpect(jsonPath("$.secondSurname").value("López"))
                .andExpect(jsonPath("$.birthDate").value("1990-05-17"))
                .andExpect(jsonPath("$.email").value("ana@example.com"))
                .andExpect(jsonPath("$.phone").value("600000000"))
                .andExpect(jsonPath("$.address").value("Rúa do Vilar 1"))
                .andExpect(jsonPath("$.closedAt").isEmpty())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    // A closed customer is still there, with the time it was closed (ISO 8601)
    @Test
    void getCustomer_closed_showsWhenItWasClosed() throws Exception {
        Customer customer = new Customer();
        customer.setId(7L);
        customer.setFirstName("Ana");
        customer.setClosedAt(OffsetDateTime.parse("2026-11-30T09:00:00Z"));
        when(customerService.getCustomer(7L)).thenReturn(customer);

        mockMvc.perform(get("/api/customers/7").with(asCustomer(7L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.closedAt").value("2026-11-30T09:00:00Z"));
    }

    @Test
    void getCustomer_missing_returns404Problem() throws Exception {
        when(customerService.getCustomer(7L)).thenThrow(new ResourceNotFoundException("Customer 7 not found"));

        mockMvc.perform(get("/api/customers/7").with(asCustomer(7L)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Customer 7 not found"));
    }

    // The id is a Long: anything else is the client's mistake, answered before the service runs
    @Test
    void getCustomer_idNotANumber_returns400AndNeverCallsTheService() throws Exception {
        mockMvc.perform(get("/api/customers/abc").with(asCustomer(7L)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));

        verify(customerService, never()).getById(any());
    }

    @Test
    void patchCustomer_jsonPatchBody_returns204AndPassesTheOperations() throws Exception {
        mockMvc.perform(patch("/api/customers/7").with(asCustomer(7L))
                        .contentType("application/json-patch+json")
                        .content("""
                                [{"op": "replace", "path": "/phone", "value": "611111111"}]
                                """))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(customerService).patchContact(7L, List.of(new JsonPatchOperation(
                JsonPatchOperationType.REPLACE, "/phone", StringNode.valueOf("611111111"))));
    }

    // A JSON Patch is a list of instructions, not the new data: plain JSON is the wrong media type
    @Test
    void patchCustomer_plainJsonBody_returns415AndNeverCallsTheService() throws Exception {
        mockMvc.perform(patch("/api/customers/7").with(asCustomer(7L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                [{"op": "replace", "path": "/phone", "value": "611111111"}]
                                """))
                .andExpect(status().isUnsupportedMediaType());

        verify(customerService, never()).patchContact(anyLong(), anyList());
    }

    // move is valid JSON Patch, but not one of the operations we support: the body cannot be read
    @Test
    void patchCustomer_unsupportedOperation_returns400AndNeverCallsTheService() throws Exception {
        mockMvc.perform(patch("/api/customers/7").with(asCustomer(7L))
                        .contentType("application/json-patch+json")
                        .content("""
                                [{"op": "move", "from": "/phone", "path": "/address"}]
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));

        verify(customerService, never()).patchContact(anyLong(), anyList());
    }

    @Test
    void closeCustomer_returns204WithoutBody() throws Exception {
        mockMvc.perform(delete("/api/customers/7").with(asCustomer(7L)))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(customerService).closeCustomer(7L);
    }

    @Test
    void closeCustomer_unknown_returns404Problem() throws Exception {
        doThrow(new ResourceNotFoundException("Customer 7 not found")).when(customerService).closeCustomer(7L);

        mockMvc.perform(delete("/api/customers/7").with(asCustomer(7L)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Customer 7 not found"));
    }
}
