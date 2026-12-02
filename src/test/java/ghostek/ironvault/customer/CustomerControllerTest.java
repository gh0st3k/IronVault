package ghostek.ironvault.customer;

import ghostek.ironvault.common.security.SecurityConfig;
import ghostek.ironvault.customer.dto.CustomerResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
}
