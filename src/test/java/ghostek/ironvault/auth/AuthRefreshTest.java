package ghostek.ironvault.auth;

import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.customer.Customer;
import ghostek.ironvault.customer.CustomerRepository;
import ghostek.ironvault.customer.DocumentType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Refresh tokens (course page 26, kept in an HttpOnly cookie instead of the JSON body, so a script in
// the page can never read them)
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AuthRefreshTest {

    private static final String PASSWORD = "CorrectHorse42!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbc;

    private Customer ana;

    @BeforeEach
    void saveAna() {
        jdbc.update("delete from refresh_tokens");
        customerRepository.deleteAll();
        ana = customerRepository.save(ana());
    }

    @Test
    void login_setsTheRefreshCookieWithItsProtections() throws Exception {
        MvcResult login = login("ana@example.com", PASSWORD);

        String setCookie = login.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertThat(setCookie).startsWith("refresh_token=")
                .contains("Path=/api/auth", "Max-Age=604800", "Secure", "HttpOnly", "SameSite=Strict");
        assertThat(login.getResponse().getCookie("refresh_token").getValue()).hasSizeGreaterThanOrEqualTo(43);
    }

    // The token itself is never stored, only its SHA-256
    @Test
    void login_storesOnlyTheHashOfTheRefreshToken() throws Exception {
        String token = login("ana@example.com", PASSWORD).getResponse().getCookie("refresh_token").getValue();

        assertThat(jdbc.queryForObject("select count(*) from refresh_tokens where token_hash = ?", Long.class,
                token)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from refresh_tokens", Long.class)).isEqualTo(1);
    }

    private MvcResult login(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\": \"%s\", \"password\": \"%s\"}".formatted(email, password)))
                .andExpect(status().isOk())
                .andReturn();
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
