package ghostek.ironvault.card;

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

// The example bodies of the card endpoints in the API docs (#299), found by name under each operation
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CardApiDocsExamplesTest {

    private static final String PAY = "$.paths['/api/cards/{id}/payments'].post";
    private static final String STATUS = "$.paths['/api/cards/{id}/status'].put";
    private static final String PATCH = "$.paths['/api/cards/{id}'].patch";
    private static final String PROBLEM = ".content['application/problem+json'].examples";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void payment_hasAnExampleForEachAnswer() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(PAY + ".responses['201'].content['application/json'].examples['payment'].value.merchant")
                        .value("Cafe Central"))
                .andExpect(jsonPath(PAY + ".responses['400']" + PROBLEM + "['missingAmount'].value.errors.amount")
                        .value("Amount is required"))
                .andExpect(jsonPath(PAY + ".responses['409']" + PROBLEM + "['dailyLimitPassed'].value.detail")
                        .value("Card 1 has 24.50 left of its daily limit of 50.00 today"))
                .andExpect(jsonPath(PAY + ".responses['422']" + PROBLEM + "['notEnoughMoney'].value.title")
                        .value("Insufficient funds"));
    }

    @Test
    void status_hasARequestExampleAndTheCancelledCard() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(STATUS + ".requestBody.content['application/json'].examples['block'].value.status")
                        .value("BLOCKED"))
                .andExpect(jsonPath(STATUS + ".responses['409']" + PROBLEM + "['cancelledCard'].value.detail")
                        .value("Card 1 is cancelled and cannot change its status"));
    }

    @Test
    void patch_hasARequestExampleAndAnotherPath() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(PATCH + ".requestBody.content['application/json-patch+json'].examples['newLimit']"
                        + ".value[0].path").value("/dailyLimit"))
                .andExpect(jsonPath(PATCH + ".responses['422']" + PROBLEM + "['anotherPath'].value.errors['/status']")
                        .value("Only /dailyLimit can be patched"));
    }
}
