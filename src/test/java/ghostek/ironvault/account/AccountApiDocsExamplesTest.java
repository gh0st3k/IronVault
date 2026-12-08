package ghostek.ironvault.account;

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

// The example bodies of the account endpoints in the API docs (#328), found by name under each operation
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AccountApiDocsExamplesTest {

    private static final String OPEN = "$.paths['/api/customers/{customerId}/accounts'].post";
    private static final String CLOSE = "$.paths['/api/accounts/{iban}'].delete";
    private static final String STATUS = "$.paths['/api/accounts/{iban}/status'].put";
    private static final String PROBLEM = ".content['application/problem+json'].examples";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void open_hasARequestAndTheOpenedAccount() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(OPEN + ".requestBody.content['application/json'].examples['checkingInEur'].value.type")
                        .value("CHECKING"))
                .andExpect(jsonPath(OPEN + ".responses['201'].content['application/json'].examples['opened'].value.status")
                        .value("ACTIVE"));
    }

    @Test
    void close_hasBothRefusals() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(CLOSE + ".responses['409']" + PROBLEM + "['hasABalance'].value.detail")
                        .value("Account ES8099990001450000000001 has a balance and cannot be closed"))
                .andExpect(jsonPath(CLOSE + ".responses['409']" + PROBLEM + "['frozen'].value.detail")
                        .value("Account ES8099990001450000000001 is frozen and cannot be closed"));
    }

    @Test
    void status_hasARequestAndTheRefusalOfClosed() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(STATUS + ".requestBody.content['application/json'].examples['freeze'].value.status")
                        .value("FROZEN"))
                .andExpect(jsonPath(STATUS + ".responses['400']" + PROBLEM + "['closedByStatus'].value.detail")
                        .value("An account is closed with DELETE /api/accounts/{iban}, not with a status"));
    }
}
