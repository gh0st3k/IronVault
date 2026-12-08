package ghostek.ironvault.common.security;

import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.auth.JwtService;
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
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// With the profile keycloak the API accepts the tokens of two issuers. No Keycloak runs: the tests sign tokens
// with an RSA key of their own, and the decoder bean of Keycloak is replaced by one that knows its public key.
// It runs the same checks as the real one (KeycloakConfig.validator), so the audience and the issuer are tested
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("keycloak")
class KeycloakIssuerTest {

    // @TestBean (Spring Framework) replaces the bean of that name with what the static method returns
    @TestBean(name = "keycloakJwtDecoder", methodName = "keycloakDecoder")
    private JwtDecoder keycloakDecoder;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private JwtService jwtService;

    private Customer ana;
    private Customer bruno;

    static JwtDecoder keycloakDecoder() {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(KeycloakTestTokens.publicKey()).build();
        decoder.setJwtValidator(KeycloakConfig.validator(KeycloakTestTokens.ISSUER));
        return decoder;
    }

    @BeforeEach
    void saveCustomers() {
        customerRepository.deleteAll();
        ana = customerRepository.save(customer("ana@example.com", "11111111H"));
        bruno = customerRepository.save(customer("bruno@example.com", "22222222J"));
    }

    @Test
    void keycloakCustomer_readsOwnCustomer() throws Exception {
        mockMvc.perform(get("/api/customers/{id}", ana.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(KeycloakTestTokens.customer(ana.getId()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(ana.getId()));
    }

    @Test
    void keycloakCustomer_cannotReadAnotherCustomer() throws Exception {
        mockMvc.perform(get("/api/customers/{id}", bruno.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearer(KeycloakTestTokens.customer(ana.getId()))))
                .andExpect(status().isForbidden());
    }

    @Test
    void keycloakAdmin_readsTheCustomerList() throws Exception {
        mockMvc.perform(get("/api/customers").header(HttpHeaders.AUTHORIZATION, bearer(KeycloakTestTokens.admin())))
                .andExpect(status().isOk());
    }

    @Test
    void keycloakCustomer_cannotReadTheCustomerList() throws Exception {
        mockMvc.perform(get("/api/customers")
                        .header(HttpHeaders.AUTHORIZATION, bearer(KeycloakTestTokens.customer(ana.getId()))))
                .andExpect(status().isForbidden());
    }

    @Test
    void keycloakToken_ofAnotherAudience_returns401() throws Exception {
        String token = KeycloakTestTokens.token(KeycloakTestTokens.ISSUER, "another-api", Duration.ofMinutes(5),
                String.valueOf(ana.getId()), List.of("CUSTOMER"));

        expect401(token);
    }

    @Test
    void keycloakToken_expired_returns401() throws Exception {
        String token = KeycloakTestTokens.token(KeycloakTestTokens.ISSUER, "ironvault-api", Duration.ofMinutes(-10),
                String.valueOf(ana.getId()), List.of("CUSTOMER"));

        expect401(token);
    }

    @Test
    void token_ofAnUnknownIssuer_returns401() throws Exception {
        String token = KeycloakTestTokens.token("http://evil.example/realms/ironvault", "ironvault-api",
                Duration.ofMinutes(5), String.valueOf(ana.getId()), List.of("CUSTOMER"));

        expect401(token);
    }

    // Neither a customer (no customer_id) nor an administrator
    @Test
    void keycloakToken_withoutCustomerIdAndNotAdmin_returns401() throws Exception {
        String token = KeycloakTestTokens.token(KeycloakTestTokens.ISSUER, "ironvault-api", Duration.ofMinutes(5),
                null, List.of("CUSTOMER"));

        expect401(token);
    }

    @Test
    void ourOwnToken_stillWorks() throws Exception {
        String token = jwtService.generateToken(String.valueOf(ana.getId()), List.of("CUSTOMER"));

        mockMvc.perform(get("/api/customers/{id}", ana.getId()).header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk());
    }

    private void expect401(String token) throws Exception {
        mockMvc.perform(get("/api/customers/{id}", ana.getId()).header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isUnauthorized());
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private Customer customer(String email, String document) {
        Customer customer = new Customer();
        customer.setDocumentType(DocumentType.DNI);
        customer.setDocumentCountry("ES");
        customer.setDocumentNumber(document);
        customer.setPasswordHash("not-used-here");
        customer.setFirstName("Test");
        customer.setFirstSurname("Customer");
        customer.setEmail(email);
        customer.setPhone("600000000");
        customer.setAddress("Rúa do Vilar 1");
        customer.setBirthDate(LocalDate.of(1990, 5, 17));
        return customer;
    }
}
