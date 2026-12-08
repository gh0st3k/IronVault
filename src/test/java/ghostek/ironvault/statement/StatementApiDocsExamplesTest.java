package ghostek.ironvault.statement;

import ghostek.ironvault.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The example bodies of the statement endpoints in the API docs (#329), found by name under each operation
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class StatementApiDocsExamplesTest {

    private static final String REQUEST = "$.paths['/api/accounts/{iban}/statements'].post";
    private static final String DELETE = "$.paths['/api/statements/{id}'].delete";
    private static final String JSON = ".content['application/json'].examples";
    private static final String PROBLEM = ".content['application/problem+json'].examples";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void request_hasThePendingAnswerAndTheFutureMonth() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(REQUEST + ".responses['202']" + JSON + "['pending'].value.status").value("PENDING"))
                .andExpect(jsonPath(REQUEST + ".responses['400']" + PROBLEM + "['futureMonth'].value.detail")
                        .value("Month 2099-01 has not started yet"));
    }

    @Test
    void delete_hasThePendingRefusal() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(DELETE + ".responses['409']" + PROBLEM + "['stillPending'].value.detail")
                        .value("Statement 2 is still being built and cannot be deleted"));
    }
}
