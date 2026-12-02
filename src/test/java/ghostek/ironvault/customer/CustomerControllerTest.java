package ghostek.ironvault.customer;

import ghostek.ironvault.common.exception.ResourceNotFoundException;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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

    @Test
    void createCustomer_validBody_returns201WithLocationOfTheNewId() throws Exception {
        when(customerService.registerCustomer(any())).thenReturn(new CustomerResponse(7L, "Ana"));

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

        verify(customerService, never()).registerCustomer(any());
    }

    // Broken JSON and an unknown document type fail while Jackson reads the body, before @Valid even runs
    @ParameterizedTest
    @ValueSource(strings = {"{\"documentType\": ", "{\"documentType\": \"LICENSE\"}"})
    void createCustomer_unreadableBody_returns400ProblemAndNeverCallsTheService(String body) throws Exception {
        mockMvc.perform(post("/api/customers").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));

        verify(customerService, never()).registerCustomer(any());
    }

    // The service hands over the whole entity: the controller must only show the public fields
    @Test
    void getCustomer_existing_returns200WithoutPrivateFields() throws Exception {
        Customer customer = new Customer();
        customer.setId(7L);
        customer.setFirstName("Ana");
        customer.setEmail("ana@example.com");
        customer.setPasswordHash("$argon2id$fake");
        when(customerService.getById(7L)).thenReturn(customer);

        mockMvc.perform(get("/api/customers/7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.firstName").value("Ana"))
                .andExpect(jsonPath("$.email").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void getCustomer_missing_returns404Problem() throws Exception {
        when(customerService.getById(7L)).thenThrow(new ResourceNotFoundException("Customer 7 not found"));

        mockMvc.perform(get("/api/customers/7"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Customer 7 not found"));
    }

    // The id is a Long: anything else is the client's mistake, answered before the service runs
    @Test
    void getCustomer_idNotANumber_returns400AndNeverCallsTheService() throws Exception {
        mockMvc.perform(get("/api/customers/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));

        verify(customerService, never()).getById(any());
    }
}
