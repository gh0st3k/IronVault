package ghostek.ironvault.auth;

import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.customer.Customer;
import ghostek.ironvault.customer.CustomerRepository;
import ghostek.ironvault.customer.DocumentType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// POST /api/auth/login through the whole application: Argon2id hash in PostgreSQL, AuthenticationManager, JWT
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AuthLoginTest {

    private static final String PASSWORD = "CorrectHorse42!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtDecoder jwtDecoder;

    @Autowired
    private JsonMapper jsonMapper;

    // The admin's login as configured (build.gradle gives the tests development values)
    @Value("${app.admin.email}")
    private String adminEmail;

    @Value("${app.admin.password}")
    private String adminPassword;

    private Customer ana;

    @BeforeEach
    void saveAna() {
        customerRepository.deleteAll();
        ana = customerRepository.save(ana());
    }

    // The token is checked with the application's own decoder: signature, expiry and claims
    @Test
    void login_rightPassword_returnsAnAccessTokenForTheCustomer() throws Exception {
        String body = login("ana@example.com", PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andReturn().getResponse().getContentAsString();

        Jwt jwt = jwtDecoder.decode(jsonMapper.readTree(body).get("accessToken").asString());
        assertEquals(String.valueOf(ana.getId()), jwt.getSubject());
        assertEquals(List.of("CUSTOMER"), jwt.getClaimAsStringList("roles"));
    }

    @Test
    void login_emailWithCapitals_stillWorks() throws Exception {
        login(" Ana@Example.COM ", PASSWORD).andExpect(status().isOk());
    }

    // Unknown email and wrong password answer the same: nobody can probe which emails are customers
    @ParameterizedTest
    @CsvSource({"ana@example.com, WrongHorse42!", "nobody@example.com, CorrectHorse42!"})
    void login_wrongCredentials_returns401(String email, String password) throws Exception {
        login(email, password)
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Invalid email or password"));
    }

    // The admin has no customer row: the token's subject is "admin" and its role ADMIN, which the
    // admin-only endpoints ask for
    @Test
    void login_configuredAdmin_returnsAnAdminTokenThatListsCustomers() throws Exception {
        String body = login(adminEmail, adminPassword)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        String token = jsonMapper.readTree(body).get("accessToken").asString();
        Jwt jwt = jwtDecoder.decode(token);
        assertEquals("admin", jwt.getSubject());
        assertEquals(List.of("ADMIN"), jwt.getClaimAsStringList("roles"));

        mockMvc.perform(get("/api/customers").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    void login_adminWithWrongPassword_returnsTheUsual401() throws Exception {
        login(adminEmail, "not-the-admin-password")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Invalid email or password"));
    }

    @Test
    void login_closedCustomer_returns401() throws Exception {
        ana.setClosedAt(OffsetDateTime.now());
        customerRepository.save(ana);

        login("ana@example.com", PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Invalid email or password"));
    }

    // The same limit as at registration: a huge text never reaches the database query
    @Test
    void login_emailLongerThanAnyRegisteredOne_returns400() throws Exception {
        login("a".repeat(321), PASSWORD)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.email").value("Email must be at most 320 characters"));
    }

    @Test
    void login_blankPassword_returns400BeforeAnyCheck() throws Exception {
        login("ana@example.com", "")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.password").value("Password is required"));
    }

    private ResultActions login(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email": "%s", "password": "%s"}
                        """.formatted(email, password)));
    }

    private Customer ana() {
        Customer customer = new Customer();
        customer.setDocumentType(DocumentType.DNI);
        customer.setDocumentCountry("ES");
        customer.setDocumentNumber("11111111H");
        customer.setPasswordHash(passwordEncoder.encode(PASSWORD));
        customer.setFirstName("Ana");
        customer.setFirstSurname("García");
        customer.setEmail("ana@example.com");
        customer.setPhone("600000000");
        customer.setAddress("Rúa do Vilar 1");
        customer.setBirthDate(LocalDate.of(1990, 5, 17));
        return customer;
    }
}
