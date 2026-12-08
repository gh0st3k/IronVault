package ghostek.ironvault.demo;

import ghostek.ironvault.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// A run that others can reach sets DEMO_PASSWORD, which reaches the app as app.demo.password. The customers get
// that password, and the one published in the README no longer opens anything
@SpringBootTest(properties = "app.demo.password=Another-Demo-Pass-1")
@AutoConfigureMockMvc
@ActiveProfiles("demo")
@Import(TestcontainersConfiguration.class)
class DemoPasswordTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void demoPasswordSet_customerLogsInWithIt() throws Exception {
        login("Another-Demo-Pass-1").andExpect(status().isOk());
    }

    @Test
    void demoPasswordSet_readmePasswordIsRejected() throws Exception {
        login("IronVault-Demo-26").andExpect(status().isUnauthorized());
    }

    private ResultActions login(String password) throws Exception {
        return mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": \"%s\", \"password\": \"%s\"}".formatted(DemoData.ANA_EMAIL, password)));
    }
}
