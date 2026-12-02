package ghostek.ironvault.customer;

import ghostek.ironvault.TestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Whole registration flow against a real PostgreSQL in Docker, so the Flyway
// schema and its constraints are tested too, not only the Java code
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CustomerRegistrationTest {

    private static final String PASSWORD = "CorrectHorse42!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CustomerRepository customerRepository;

    @Value("${app.admin.email}")
    private String adminEmail;

    @BeforeEach
    void cleanDatabase() {
        customerRepository.deleteAll();
    }

    @Test
    void register_validRequest_storesNormalizedCustomerWithHashAndTimestamp() throws Exception {
        MvcResult result = register("12345678-z", "Ana@Example.com", PASSWORD)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.firstName").value("Ana"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.documentNumber").doesNotExist())
                .andReturn();

        Customer saved = customerRepository.findByEmail("ana@example.com").orElseThrow();
        assertThat(result.getResponse().getHeader("Location")).endsWith("/api/customers/" + saved.getId());
        assertThat(saved.getDocumentNumber()).isEqualTo("12345678Z");
        assertThat(saved.getPasswordHash()).startsWith("$argon2id$");
        assertThat(saved.getCreatedAt()).isNotNull();
    }

    @Test
    void register_sameDocumentTwice_returns409() throws Exception {
        register("12345678Z", "ana@example.com", PASSWORD).andExpect(status().isCreated());

        register("12345678Z", "other@example.com", PASSWORD)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.title").value("Already registered"));

        assertThat(customerRepository.count()).isEqualTo(1);
    }

    // The admin is not a customer, but its email still means one person: nobody can register with it
    @Test
    void register_adminEmail_returns409() throws Exception {
        register("12345678Z", adminEmail.toUpperCase(Locale.ROOT), PASSWORD)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("A customer with this email already exists"));

        assertThat(customerRepository.count()).isZero();
    }

    @Test
    void register_sameEmailTwice_returns409() throws Exception {
        register("12345678Z", "ana@example.com", PASSWORD).andExpect(status().isCreated());

        // Different case on purpose: emails are compared lowercased
        register("87654321X", "ANA@example.com", PASSWORD)
                .andExpect(status().isConflict());

        assertThat(customerRepository.count()).isEqualTo(1);
    }

    @Test
    void register_passwordsDoNotMatch_returns400AndSavesNothing() throws Exception {
        register("12345678Z", "ana@example.com", "SomethingElse42!")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.title").value("Invalid input"));

        assertThat(customerRepository.count()).isZero();
    }

    @Test
    void register_blankNameAndBadEmail_returns400AndSavesNothing() throws Exception {
        String body = """
                {
                  "documentType": "DNI",
                  "documentCountry": "ES",
                  "documentNumber": "12345678Z",
                  "password": "%s",
                  "confirmPassword": "%s",
                  "firstName": " ",
                  "firstSurname": "García",
                  "email": "not-an-email",
                  "phone": "600000000",
                  "address": "Rúa do Vilar 1",
                  "birthDate": "1990-05-17"
                }
                """.formatted(PASSWORD, PASSWORD);

        mockMvc.perform(post("/api/customers").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.errors.firstName").value("First name is required"))
                .andExpect(jsonPath("$.errors.email").value("Please provide a valid email address"))
                .andExpect(jsonPath("$.errors.firstSurname").doesNotExist());

        assertThat(customerRepository.count()).isZero();
    }

    @Test
    void register_turns18Today_returns201() throws Exception {
        register("12345678Z", "ana@example.com", PASSWORD, LocalDate.now().minusYears(18))
                .andExpect(status().isCreated());
    }

    @Test
    void register_turns18Tomorrow_returns400AndSavesNothing() throws Exception {
        register("12345678Z", "ana@example.com", PASSWORD, LocalDate.now().minusYears(18).plusDays(1))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid input"))
                .andExpect(jsonPath("$.detail").value("Customers must be at least 18 years old"));

        assertThat(customerRepository.count()).isZero();
    }

    @Test
    void register_emptyBody_returns400() throws Exception {
        mockMvc.perform(post("/api/customers").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    private ResultActions register(String documentNumber, String email, String confirmPassword) throws Exception {
        return register(documentNumber, email, confirmPassword, LocalDate.of(1990, 5, 17));
    }

    private ResultActions register(String documentNumber, String email, String confirmPassword,
                                   LocalDate birthDate) throws Exception {
        String body = """
                {
                  "documentType": "DNI",
                  "documentCountry": "es",
                  "documentNumber": "%s",
                  "password": "%s",
                  "confirmPassword": "%s",
                  "firstName": "Ana",
                  "firstSurname": "García",
                  "email": "%s",
                  "phone": "+34 600 000 000",
                  "address": "Rúa do Vilar 1, Santiago",
                  "birthDate": "%s"
                }
                """.formatted(documentNumber, PASSWORD, confirmPassword, email, birthDate);

        return mockMvc.perform(post("/api/customers")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }
}
