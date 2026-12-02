package ghostek.ironvault.common.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.auth.JwtService;
import ghostek.ironvault.customer.Customer;
import ghostek.ironvault.customer.CustomerRepository;
import ghostek.ironvault.customer.DocumentType;
import jakarta.servlet.RequestDispatcher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The security filter chain of the whole application: which requests need an access token, and what happens
// without a good one. Logging in and registering without a token are covered by AuthLoginTest and
// CustomerRegistrationTest, which send none
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ApiSecurityTest {

    private static final String PASSWORD = "CorrectHorse42!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtEncoder jwtEncoder;

    @Autowired
    private JsonMapper jsonMapper;

    private Customer ana;

    @BeforeEach
    void saveAna() {
        customerRepository.deleteAll();
        ana = customerRepository.save(ana());
    }

    @Test
    void protectedEndpoint_withoutToken_returns401Problem() throws Exception {
        mockMvc.perform(get("/api/customers"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, startsWith("Bearer")))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("A valid access token is required"));
    }

    // The whole way, as a client does it: log in, then send the token as "Authorization: Bearer ..."
    @Test
    void protectedEndpoint_withTokenFromLogin_answers() throws Exception {
        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "ana@example.com", "password": "%s"}
                                """.formatted(PASSWORD)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String token = jsonMapper.readTree(body).get("accessToken").asString();

        mockMvc.perform(get("/api/customers/{id}", ana.getId()).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(ana.getId()));
    }

    enum BadToken { NOT_A_JWT, EXPIRED, ANOTHER_ISSUER, ANOTHER_KEY }

    @ParameterizedTest
    @EnumSource(BadToken.class)
    void protectedEndpoint_withBadToken_returns401(BadToken bad) throws Exception {
        mockMvc.perform(get("/api/customers/{id}", ana.getId()).header(HttpHeaders.AUTHORIZATION, "Bearer " + token(bad)))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, startsWith("Bearer error=\"invalid_token\"")))
                .andExpect(jsonPath("$.detail").value("A valid access token is required"));
    }

    // Open without a token: the API docs and the health check
    @ParameterizedTest
    @ValueSource(strings = {"/v3/api-docs", "/actuator/health"})
    void publicEndpoint_withoutToken_answers(String path) throws Exception {
        mockMvc.perform(get(path)).andExpect(status().isOk());
    }

    // Swagger UI shows an Authorize button and sends the token with every call it makes
    @Test
    void apiDocs_describeTheBearerToken() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath("$.components.securitySchemes.bearer.type").value("http"))
                .andExpect(jsonPath("$.components.securitySchemes.bearer.scheme").value("bearer"))
                .andExpect(jsonPath("$.security[0].bearer").isArray());
    }

    // ...but not for the two operations that work without one
    @Test
    void apiDocs_loginAndRegistrationNeedNoToken() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath("$.paths['/api/auth/login'].post.security").isEmpty())
                .andExpect(jsonPath("$.paths['/api/customers'].post.security").isEmpty())
                .andExpect(jsonPath("$.paths['/api/customers'].get.security").doesNotExist());
    }

    // When a public request fails, Spring forwards it to /error. If /error needed a token, a failed login
    // would come back as 401 instead of its real error
    @Test
    void errorPage_withoutToken_keepsTheRealStatus() throws Exception {
        mockMvc.perform(get("/error").requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 500))
                .andExpect(status().isInternalServerError());
    }

    private String token(BadToken bad) {
        Instant now = Instant.now();
        return switch (bad) {
            case NOT_A_JWT -> "not-a-jwt";
            case EXPIRED -> signed(jwtEncoder, JwtService.ISSUER, now.minus(Duration.ofHours(1)));
            case ANOTHER_ISSUER -> signed(jwtEncoder, "someone-else", now);
            case ANOTHER_KEY -> signed(new NimbusJwtEncoder(new ImmutableSecret<>(new SecretKeySpec(
                    "another-secret-that-is-also-long-enough-x".getBytes(StandardCharsets.UTF_8), "HmacSHA256"))),
                    JwtService.ISSUER, now);
        };
    }

    private String signed(JwtEncoder encoder, String issuer, Instant issuedAt) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .issuedAt(issuedAt)
                .expiresAt(issuedAt.plus(JwtService.ACCESS_TOKEN_TTL))
                .subject(String.valueOf(ana.getId()))
                .claim("roles", List.of("CUSTOMER"))
                .build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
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
