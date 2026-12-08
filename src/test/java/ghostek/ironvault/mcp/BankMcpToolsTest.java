package ghostek.ironvault.mcp;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.AccountRepository;
import ghostek.ironvault.card.CardRepository;
import ghostek.ironvault.transaction.TransactionRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The MCP server at /mcp (course page 28): JSON-RPC 2.0 requests through the same security chain as REST.
// The stateless transport answers each request on its own, so no initialize call is needed first
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class BankMcpToolsTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private CardRepository cardRepository;

    @AfterEach
    void deleteAll() {
        transactionRepository.deleteAll();
        cardRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void toolsList_withToken_listsTheFourToolsWithTheirInputSchemas() throws Exception {
        long ana = registerCustomer();

        rpc(mcp("tools/list", "{}").with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.tools[*].name")
                        .value(containsInAnyOrder("get_balance", "list_recent_transactions", "list_accounts", "list_cards")))
                .andExpect(jsonPath("$.result.tools[?(@.name == 'get_balance')].inputSchema.properties.iban")
                        .exists())
                .andExpect(jsonPath("$.result.tools[?(@.name == 'list_recent_transactions')]"
                        + ".inputSchema.properties.limit").exists())
                .andExpect(jsonPath("$.result.tools[*].annotations.readOnlyHint").value(contains(true, true, true, true)))
                .andExpect(jsonPath("$.result.tools[*].annotations.destructiveHint").value(contains(false, false, false, false)));
    }

    @Test
    void getBalance_owner_returnsTheBalance() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        deposit(ana, iban, "125.50");

        rpc(callTool("get_balance", "{\"iban\": \"%s\"}".formatted(iban)).with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.isError").value(false))
                .andExpect(jsonPath("$.result.content[0].text").value(containsString("\"iban\":\"" + iban + "\"")))
                .andExpect(jsonPath("$.result.content[0].text").value(containsString("\"balance\":125.50")))
                .andExpect(jsonPath("$.result.content[0].text").value(containsString("\"currency\":\"EUR\"")));
    }

    // @PreAuthorize refuses the call; the client gets a tool error and never the balance
    @Test
    void getBalance_anotherCustomersAccount_returnsAToolErrorWithoutTheBalance() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        deposit(ana, iban, "125.50");

        rpc(callTool("get_balance", "{\"iban\": \"%s\"}".formatted(iban)).with(asCustomer(registerCustomer())))
                .andExpect(jsonPath("$.result.isError").value(true))
                .andExpect(content().string(not(containsString("125.5"))));
    }

    @Test
    void listRecentTransactions_limitTwo_returnsTheLastTwoNewestFirst() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        deposit(ana, iban, "10.00");
        deposit(ana, iban, "20.00");
        deposit(ana, iban, "30.00");

        MvcResult result = rpc(callTool("list_recent_transactions",
                "{\"iban\": \"%s\", \"limit\": 2}".formatted(iban)).with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.isError").value(false))
                .andReturn();

        String text = JsonPath.read(result.getResponse().getContentAsString(), "$.result.content[0].text");
        assertThat(JsonPath.<Integer>read(text, "$.length()")).isEqualTo(2);
        assertThat(JsonPath.<Double>read(text, "$[0].amount")).isEqualTo(30.0);
        assertThat(JsonPath.<Double>read(text, "$[1].amount")).isEqualTo(20.0);
        assertThat(JsonPath.<String>read(text, "$[0].type")).isEqualTo("DEPOSIT");
        assertThat(JsonPath.<Double>read(text, "$[0].balanceAfter")).isEqualTo(60.0);
    }

    @Test
    void listRecentTransactions_limitFifty_returnsAToolError() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        deposit(ana, iban, "10.00");

        rpc(callTool("list_recent_transactions", "{\"iban\": \"%s\", \"limit\": 50}".formatted(iban))
                .with(asCustomer(ana)))
                .andExpect(jsonPath("$.result.isError").value(true));
    }

    // No IBAN needed: the caller's accounts come from the token
    @Test
    void listAccounts_customerWithTwoAccounts_returnsBoth() throws Exception {
        long ana = registerCustomer();
        String first = openAccount(ana);
        String second = openAccount(ana);
        deposit(ana, first, "125.50");

        MvcResult result = rpc(callTool("list_accounts", "{}").with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.isError").value(false))
                .andReturn();

        String text = JsonPath.read(result.getResponse().getContentAsString(), "$.result.content[0].text");
        assertThat(JsonPath.<Integer>read(text, "$.length()")).isEqualTo(2);
        assertThat(JsonPath.<String>read(text, "$[0].iban")).isEqualTo(first);
        assertThat(JsonPath.<String>read(text, "$[0].currency")).isEqualTo("EUR");
        assertThat(JsonPath.<Double>read(text, "$[0].balance")).isEqualTo(125.5);
        assertThat(JsonPath.<String>read(text, "$[1].iban")).isEqualTo(second);
    }

    // An administrator is not a customer and owns no accounts or cards
    @Test
    void listAccountsAndCards_admin_returnEmptyLists() throws Exception {
        MvcResult cards = rpc(callTool("list_cards", "{}").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.isError").value(false))
                .andReturn();
        assertThat(JsonPath.<Integer>read(
                JsonPath.<String>read(cards.getResponse().getContentAsString(), "$.result.content[0].text"),
                "$.length()")).isZero();

        MvcResult result = rpc(callTool("list_accounts", "{}").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.isError").value(false))
                .andReturn();

        String text = JsonPath.read(result.getResponse().getContentAsString(), "$.result.content[0].text");
        assertThat(JsonPath.<Integer>read(text, "$.length()")).isZero();
    }

    // The card as GET /api/customers/{customerId}/cards answers it in 2.0, masked, with the limit's currency
    @Test
    void listCards_customerWithACard_returnsItMasked() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        mockMvc.perform(post("/api/accounts/{iban}/cards", iban).with(asCustomer(ana)))
                .andExpect(status().isCreated());

        MvcResult result = rpc(callTool("list_cards", "{}").with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.isError").value(false))
                .andReturn();

        String text = JsonPath.read(result.getResponse().getContentAsString(), "$.result.content[0].text");
        assertThat(JsonPath.<Integer>read(text, "$.length()")).isEqualTo(1);
        assertThat(JsonPath.<String>read(text, "$[0].maskedNumber")).matches("\\*{4} \\*{4} \\*{4} \\d{4}");
        assertThat(JsonPath.<String>read(text, "$[0].status")).isEqualTo("ACTIVE");
        assertThat(JsonPath.<Double>read(text, "$[0].dailyLimit")).isEqualTo(1000.0);
        assertThat(JsonPath.<String>read(text, "$[0].currency")).isEqualTo("EUR");
        assertThat(JsonPath.<String>read(text, "$[0].accountIban")).isEqualTo(iban);
        assertThat(text).doesNotContain("number\"");
    }

    @Test
    void listCards_customerWithoutCards_returnsAnEmptyList() throws Exception {
        long ana = registerCustomer();
        openAccount(ana);

        MvcResult result = rpc(callTool("list_cards", "{}").with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.isError").value(false))
                .andReturn();

        String text = JsonPath.read(result.getResponse().getContentAsString(), "$.result.content[0].text");
        assertThat(JsonPath.<Integer>read(text, "$.length()")).isZero();
    }

    @Test
    void toolsList_withoutToken_returns401() throws Exception {
        mockMvc.perform(mcp("tools/list", "{}"))
                .andExpect(status().isUnauthorized());
    }

    private ResultActions rpc(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request);
    }

    private static MockHttpServletRequestBuilder callTool(String name, String arguments) {
        return mcp("tools/call", "{\"name\": \"%s\", \"arguments\": %s}".formatted(name, arguments));
    }

    // One JSON-RPC 2.0 request. The streamable HTTP transport asks clients to accept both JSON and an event stream
    private static MockHttpServletRequestBuilder mcp(String method, String params) {
        return post("/mcp")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                .content("{\"jsonrpc\": \"2.0\", \"id\": 1, \"method\": \"%s\", \"params\": %s}"
                        .formatted(method, params));
    }

    private void deposit(long customerId, String iban, String amount) throws Exception {
        mockMvc.perform(post("/api/accounts/{iban}/deposits", iban)
                        .with(asCustomer(customerId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": %s}".formatted(amount)))
                .andExpect(status().isCreated());
    }

    private String openAccount(long customerId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/customers/{id}/accounts", customerId)
                        .with(asCustomer(customerId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\": \"CHECKING\", \"currency\": \"EUR\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.iban");
    }

    private long registerCustomer() throws Exception {
        String unique = UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT);
        String body = """
                {
                  "documentType": "PASSPORT",
                  "documentCountry": "PT",
                  "documentNumber": "%s",
                  "password": "CorrectHorse42!",
                  "confirmPassword": "CorrectHorse42!",
                  "firstName": "Ana",
                  "firstSurname": "Silva",
                  "email": "%s@example.com",
                  "phone": "+351 910 000 000",
                  "address": "Rua Augusta 10, Lisboa",
                  "birthDate": "1990-05-17"
                }
                """.formatted(unique, unique.toLowerCase(Locale.ROOT));
        MvcResult result = mockMvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
    }
}
