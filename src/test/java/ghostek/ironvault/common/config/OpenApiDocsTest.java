package ghostek.ironvault.common.config;

import ghostek.ironvault.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The API description (course page 25) is public and must say what each endpoint answers. Nothing here sends
// a token: the docs and both viewers are open
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class OpenApiDocsTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void customers_haveATagAndDocumentThePatchErrors() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tags[*].name").value(hasItem("Customers")))
                .andExpect(jsonPath("$.paths['/api/customers/{id}'].patch.responses['415']").exists())
                .andExpect(jsonPath("$.paths['/api/customers/{id}'].patch.responses['422']"
                        + ".content['application/problem+json']").exists())
                .andExpect(jsonPath("$.paths['/api/customers'].post.responses['409']").exists());
    }

    @Test
    void auth_hasATagAndDocumentsTheRefreshCookie() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tags[*].name").value(hasItem("Authentication")))
                .andExpect(jsonPath("$.paths['/api/auth/login'].post.responses['200'].headers['Set-Cookie']").exists())
                .andExpect(jsonPath("$.paths['/api/auth/refresh'].post.responses['401']"
                        + ".content['application/problem+json']").exists())
                .andExpect(jsonPath("$.paths['/api/auth/logout'].post.responses['204']").exists());
    }

    @Test
    void notifications_haveATagAndDocumentTheStream() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tags[*].name").value(hasItem("Notifications")))
                .andExpect(jsonPath("$.paths['/api/notifications/stream'].get.responses['200']"
                        + ".content['text/event-stream']").exists())
                .andExpect(jsonPath("$.paths['/api/notifications/stream'].get.responses['403']").exists());
    }

    @Test
    void withdrawal_documentsTheInsufficientFunds422AsProblemJson() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tags[*].name").value(hasItem("Transactions")))
                .andExpect(jsonPath("$.paths['/api/accounts/{iban}/withdrawals'].post.responses['422']"
                        + ".content['application/problem+json']").exists());
    }

    @Test
    void history_documentsItsQueryParameters() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/accounts/{iban}/transactions'].get.parameters[?(@.in == 'query')].name")
                        .value(hasItems("page", "size", "sort", "type", "description")))
                .andExpect(jsonPath("$.paths['/api/accounts/{iban}/transactions/feed'].get.parameters[?(@.in == 'query')].name")
                        .value(hasItems("cursor", "limit")));
    }

    @Test
    void closingACustomer_documentsThe409ForOpenAccounts() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/customers/{id}'].delete.responses['409']"
                        + ".content['application/problem+json']").exists());
    }

    // The history answers a page ({content, page}), not one movement
    @Test
    void history_doesNotDocumentItsPageAsASingleMovement() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/accounts/{iban}/transactions'].get.responses['200']"
                        + ".content['application/json'].schema['$ref']").doesNotExist());
    }

    // A Pageable must show as its page, size and sort parameters, never as one opaque "pageable" object that
    // Swagger UI would ask for as JSON
    @Test
    void pagedLists_documentPageSizeAndSortInsteadOfAPageableObject() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/accounts/{iban}/transactions'].get.parameters[*].name")
                        .value(not(hasItem("pageable"))))
                .andExpect(jsonPath("$.paths['/api/customers'].get.parameters[*].name")
                        .value(hasItems("page", "size", "sort")))
                .andExpect(jsonPath("$.paths['/api/customers'].get.parameters[*].name")
                        .value(not(hasItem("pageable"))));
    }

    @Test
    void transfer_documentsTheIdempotencyKeyHeader() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tags[*].name").value(hasItem("Transfers")))
                .andExpect(jsonPath("$.paths['/api/transfers'].post.responses['422']"
                        + ".content['application/problem+json']").exists())
                .andExpect(jsonPath("$.paths['/api/transfers'].post.parameters[?(@.name == 'Idempotency-Key' "
                        + "&& @.in == 'header')]").isNotEmpty());
    }

    // Scalar's default path is /scalar (property scalar.path of springdoc-openapi-starter-webmvc-scalar 3.0.0)
    @Test
    void swaggerUiAndScalar_answerWithoutAToken() throws Exception {
        mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
        mockMvc.perform(get("/scalar"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("scalar")));
    }
}
