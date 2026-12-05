package ghostek.ironvault.auth;

import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.customer.Customer;
import ghostek.ironvault.customer.CustomerRepository;
import ghostek.ironvault.customer.DocumentType;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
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
import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Refresh tokens with rotation (course page 26, kept in an HttpOnly cookie instead of the JSON body, so a
// script in the page can never read them), and logging out on the server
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

    @Value("${app.admin.email}")
    private String adminEmail;

    @Value("${app.admin.password}")
    private String adminPassword;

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
        assertThat(refreshCookie(login).getValue()).hasSizeGreaterThanOrEqualTo(43);
    }

    // The token itself is never stored, only its SHA-256
    @Test
    void login_storesOnlyTheHashOfTheRefreshToken() throws Exception {
        String token = refreshCookie(login("ana@example.com", PASSWORD)).getValue();

        assertThat(jdbc.queryForObject("select count(*) from refresh_tokens where token_hash = ?", Long.class,
                token)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from refresh_tokens", Long.class)).isEqualTo(1);
    }

    @Test
    void refresh_givesANewAccessTokenAndRotatesTheCookie() throws Exception {
        Cookie first = refreshCookie(login("ana@example.com", PASSWORD));

        MvcResult refreshed = mockMvc.perform(post("/api/auth/refresh").cookie(first))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andReturn();
        Cookie second = refreshCookie(refreshed);

        assertThat(second.getValue()).isNotEqualTo(first.getValue());
        mockMvc.perform(post("/api/auth/refresh").cookie(second)).andExpect(status().isOk());
    }

    // A used token coming back after the grace window means someone has a copy: the whole family is revoked,
    // the thief's and the customer's tokens alike
    @Test
    void refresh_withAnAlreadyUsedToken_revokesTheWholeFamily() throws Exception {
        Cookie first = refreshCookie(login("ana@example.com", PASSWORD));
        Cookie second = refreshCookie(mockMvc.perform(post("/api/auth/refresh").cookie(first))
                .andExpect(status().isOk()).andReturn());
        jdbc.update("update refresh_tokens set revoked_at = now() - interval '1 minute' where revoked_at is not null");

        mockMvc.perform(post("/api/auth/refresh").cookie(first))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("Session ended"));
        mockMvc.perform(post("/api/auth/refresh").cookie(second))
                .andExpect(status().isUnauthorized());
    }

    // Two tabs reloading at once send the same cookie: the second one, seconds later, is not a theft
    @Test
    void refresh_sameTokenTwiceWithinSeconds_bothSucceedAndTheSessionGoesOn() throws Exception {
        Cookie first = refreshCookie(login("ana@example.com", PASSWORD));
        Cookie second = refreshCookie(mockMvc.perform(post("/api/auth/refresh").cookie(first))
                .andExpect(status().isOk()).andReturn());

        mockMvc.perform(post("/api/auth/refresh").cookie(first)).andExpect(status().isOk());
        mockMvc.perform(post("/api/auth/refresh").cookie(second)).andExpect(status().isOk());
    }

    // The grace window never brings back a session that was ended
    @Test
    void refresh_withAnOldTokenRightAfterLogout_returns401() throws Exception {
        Cookie first = refreshCookie(login("ana@example.com", PASSWORD));
        Cookie second = refreshCookie(mockMvc.perform(post("/api/auth/refresh").cookie(first))
                .andExpect(status().isOk()).andReturn());
        mockMvc.perform(post("/api/auth/logout").cookie(second)).andExpect(status().isNoContent());

        mockMvc.perform(post("/api/auth/refresh").cookie(first)).andExpect(status().isUnauthorized());
        assertThat(liveTokens()).isZero();
    }

    // The client calls refresh and logout exactly when its access token may have expired: an expired or
    // broken Bearer header must not stop them
    @Test
    void refreshAndLogout_ignoreTheAuthorizationHeader() throws Exception {
        Cookie cookie = refreshCookie(login("ana@example.com", PASSWORD));

        Cookie next = refreshCookie(mockMvc.perform(post("/api/auth/refresh").cookie(cookie)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer expired.or.broken"))
                .andExpect(status().isOk()).andReturn());
        mockMvc.perform(post("/api/auth/logout").cookie(next)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer expired.or.broken"))
                .andExpect(status().isNoContent());
        assertThat(liveTokens()).isZero();
    }

    @Test
    void logout_returns204_clearsTheCookie_andTheTokenNoLongerRefreshes() throws Exception {
        Cookie cookie = refreshCookie(login("ana@example.com", PASSWORD));

        MvcResult logout = mockMvc.perform(post("/api/auth/logout").cookie(cookie))
                .andExpect(status().isNoContent())
                .andReturn();

        assertThat(logout.getResponse().getHeader(HttpHeaders.SET_COOKIE))
                .startsWith("refresh_token=;").contains("Max-Age=0", "Path=/api/auth");
        mockMvc.perform(post("/api/auth/refresh").cookie(cookie)).andExpect(status().isUnauthorized());
    }

    @Test
    void logout_withoutCookie_stillReturns204() throws Exception {
        mockMvc.perform(post("/api/auth/logout")).andExpect(status().isNoContent());
    }

    @Test
    void refresh_afterTheCustomerWasClosed_returns401() throws Exception {
        Cookie cookie = refreshCookie(login("ana@example.com", PASSWORD));
        ana.setClosedAt(OffsetDateTime.now());
        customerRepository.save(ana);

        mockMvc.perform(post("/api/auth/refresh").cookie(cookie)).andExpect(status().isUnauthorized());
        assertThat(liveTokens()).isZero();
    }

    // Customers are never deleted, but a token must not outlive its subject anyway: 401, not a 500
    @Test
    void refresh_forASubjectThatNoLongerExists_returns401AndEndsTheSession() throws Exception {
        Cookie cookie = refreshCookie(login("ana@example.com", PASSWORD));
        jdbc.update("update refresh_tokens set subject = '999999'");

        mockMvc.perform(post("/api/auth/refresh").cookie(cookie))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("Session ended"));
        assertThat(liveTokens()).isZero();
    }

    @Test
    void refresh_expiredUnknownOrMissing_returns401() throws Exception {
        Cookie cookie = refreshCookie(login("ana@example.com", PASSWORD));
        jdbc.update("update refresh_tokens set expires_at = now() - interval '1 minute'");

        mockMvc.perform(post("/api/auth/refresh").cookie(cookie)).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/auth/refresh").cookie(new Cookie("refresh_token", "not-a-token")))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/auth/refresh")).andExpect(status().isUnauthorized());
    }

    @Test
    void refresh_asAdmin_returns200() throws Exception {
        Cookie cookie = refreshCookie(login(adminEmail, adminPassword));

        mockMvc.perform(post("/api/auth/refresh").cookie(cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
    }

    private MvcResult login(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\": \"%s\", \"password\": \"%s\"}".formatted(email, password)))
                .andExpect(status().isOk())
                .andReturn();
    }

    private long liveTokens() {
        return jdbc.queryForObject("select count(*) from refresh_tokens where revoked_at is null", Long.class);
    }

    private static Cookie refreshCookie(MvcResult result) {
        Cookie cookie = result.getResponse().getCookie("refresh_token");
        assertThat(cookie).as("refresh_token cookie").isNotNull();
        return new Cookie(cookie.getName(), cookie.getValue());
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
