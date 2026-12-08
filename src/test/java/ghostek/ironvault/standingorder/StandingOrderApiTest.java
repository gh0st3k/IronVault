package ghostek.ironvault.standingorder;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.AccountRepository;
import ghostek.ironvault.account.Iban;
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
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Standing orders through the API against a real PostgreSQL
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class StandingOrderApiTest {

    // Valid IBAN with our bank code that no account has
    private static final String UNKNOWN_IBAN = Iban.generate(9_999_999_999L);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private StandingOrderRepository standingOrderRepository;

    @Autowired
    private AccountRepository accountRepository;

    // Orders point to accounts: they go first
    @AfterEach
    void deleteAll() {
        standingOrderRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void create_validRequest_returns201WithLocationAndTheOrder() throws Exception {
        long ana = registerCustomer();
        String from = openAccount(ana);
        String to = openAccount(registerCustomer());

        MvcResult result = create(ana, from, body(to, "750.00", "Rent", 1))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.fromIban").value(from))
                .andExpect(jsonPath("$.toIban").value(to))
                .andExpect(jsonPath("$.amount").value(750.00))
                .andExpect(jsonPath("$.description").value("Rent"))
                .andExpect(jsonPath("$.dayOfMonth").value(1))
                .andExpect(jsonPath("$.nextRunOn").value(expectedNextRun(1).toString()))
                .andExpect(jsonPath("$.lastRunOn").isEmpty())
                .andExpect(jsonPath("$.lastStatus").isEmpty())
                .andExpect(jsonPath("$.cancelledAt").isEmpty())
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andReturn();

        long id = ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
        assertThat(result.getResponse().getHeader("Location")).endsWith("/api/standing-orders/" + id);

        list(asCustomer(ana), from)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(id));
    }

    // When today's day is the order's day, the first payment is today
    @Test
    void create_dayOfToday_runsToday() throws Exception {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        assumeTrue(today.getDayOfMonth() <= 28, "no order can have a day above 28");
        long ana = registerCustomer();
        String from = openAccount(ana);
        String to = openAccount(registerCustomer());

        create(ana, from, body(to, "10.00", null, today.getDayOfMonth()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.nextRunOn").value(today.toString()));
    }

    @Test
    void list_withoutOrders_returnsEmptyList() throws Exception {
        long ana = registerCustomer();
        String from = openAccount(ana);

        list(asCustomer(ana), from)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void list_asAdmin_returns200() throws Exception {
        long ana = registerCustomer();
        String from = openAccount(ana);
        create(ana, from, body(openAccount(registerCustomer()), "10.00", null, 5)).andExpect(status().isCreated());

        list(asAdmin(), from)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void create_forAnotherCustomersAccount_returns403AndSavesNothing() throws Exception {
        long ana = registerCustomer();
        long bea = registerCustomer();
        String from = openAccount(ana);

        create(bea, from, body(openAccount(bea), "10.00", null, 5))
                .andExpect(status().isForbidden());

        assertThat(standingOrderRepository.count()).isZero();
    }

    @Test
    void list_anotherCustomersAccount_returns403() throws Exception {
        long ana = registerCustomer();
        String from = openAccount(ana);

        list(asCustomer(registerCustomer()), from)
                .andExpect(status().isForbidden());
    }

    // Only an admin can see the 404: anyone else gets 403 for an IBAN that is not theirs
    @Test
    void list_unknownIban_asAdmin_returns404() throws Exception {
        list(asAdmin(), UNKNOWN_IBAN)
                .andExpect(status().isNotFound());
    }

    @Test
    void create_dayOfMonthOutOfRange_returns400WithTheField() throws Exception {
        long ana = registerCustomer();
        String from = openAccount(ana);
        String to = openAccount(registerCustomer());

        create(ana, from, body(to, "10.00", null, 0))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.dayOfMonth").exists());
        create(ana, from, body(to, "10.00", null, 29))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.dayOfMonth").exists());
    }

    @Test
    void create_amountZeroOrThreeDecimals_returns400WithTheField() throws Exception {
        long ana = registerCustomer();
        String from = openAccount(ana);
        String to = openAccount(registerCustomer());

        create(ana, from, body(to, "0", null, 5))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.amount").exists());
        create(ana, from, body(to, "1.001", null, 5))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.amount").exists());

        assertThat(standingOrderRepository.count()).isZero();
    }

    @Test
    void create_invalidDestinationIban_returns400() throws Exception {
        long ana = registerCustomer();
        String from = openAccount(ana);

        create(ana, from, body("ES0000000000000000000000", "10.00", null, 5))
                .andExpect(status().isBadRequest());
    }

    @Test
    void create_destinationIsTheSourceAccount_returns400() throws Exception {
        long ana = registerCustomer();
        String from = openAccount(ana);

        create(ana, from, body(from, "10.00", null, 5))
                .andExpect(status().isBadRequest());

        assertThat(standingOrderRepository.count()).isZero();
    }

    @Test
    void create_fromClosedAccount_returns409() throws Exception {
        long ana = registerCustomer();
        String from = openAccount(ana);
        String to = openAccount(registerCustomer());
        mockMvc.perform(delete("/api/accounts/{iban}", from).with(asCustomer(ana)))
                .andExpect(status().isNoContent());

        create(ana, from, body(to, "10.00", null, 5))
                .andExpect(status().isConflict());
    }

    // The destination gets the checks of a transfer when the order is created (#350): an order that can never be
    // paid is refused now, with the same answers as a transfer, instead of failing every month unnoticed
    @Test
    void create_unknownDestination_returns404AndSavesNothing() throws Exception {
        long ana = registerCustomer();
        String from = openAccount(ana);

        create(ana, from, body(UNKNOWN_IBAN, "10.00", null, 5))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Account " + UNKNOWN_IBAN + " not found"));
        assertThat(standingOrderRepository.count()).isZero();
    }

    @Test
    void create_closedOrFrozenDestination_returns409() throws Exception {
        long ana = registerCustomer();
        String from = openAccount(ana);
        long bea = registerCustomer();
        String closed = openAccount(bea);
        String frozen = openAccount(bea);
        mockMvc.perform(delete("/api/accounts/{iban}", closed).with(asCustomer(bea)))
                .andExpect(status().isNoContent());
        mockMvc.perform(put("/api/accounts/{iban}/status", frozen).with(asAdmin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"FROZEN\"}"))
                .andExpect(status().isOk());

        for (String to : new String[]{closed, frozen}) {
            create(ana, from, body(to, "10.00", null, 5))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.detail").value("The destination account cannot receive money"));
        }
        assertThat(standingOrderRepository.count()).isZero();
    }

    @Test
    void create_destinationInAnotherCurrency_returns409() throws Exception {
        long ana = registerCustomer();
        String from = openAccount(ana);
        String to = openAccount(registerCustomer(), "USD");

        create(ana, from, body(to, "10.00", null, 5))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Account " + from + " is in EUR and account " + to
                        + " in USD: transfers need the same currency"));
        assertThat(standingOrderRepository.count()).isZero();
    }

    @Test
    void cancel_owner_returns204AndTheListIsEmptyAndAgain204() throws Exception {
        long ana = registerCustomer();
        String from = openAccount(ana);
        long id = createdId(ana, from, body(openAccount(registerCustomer()), "10.00", null, 5));

        cancel(asCustomer(ana), id).andExpect(status().isNoContent());
        list(asCustomer(ana), from)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        assertThat(standingOrderRepository.findById(id).orElseThrow().getCancelledAt()).isNotNull();

        // DELETE is idempotent: the order is already cancelled, the answer is the same
        cancel(asCustomer(ana), id).andExpect(status().isNoContent());
    }

    @Test
    void cancel_asAdmin_returns204() throws Exception {
        long ana = registerCustomer();
        String from = openAccount(ana);
        long id = createdId(ana, from, body(openAccount(registerCustomer()), "10.00", null, 5));

        cancel(asAdmin(), id).andExpect(status().isNoContent());
    }

    @Test
    void cancel_anotherCustomer_returns403AndKeepsTheOrder() throws Exception {
        long ana = registerCustomer();
        String from = openAccount(ana);
        long id = createdId(ana, from, body(openAccount(registerCustomer()), "10.00", null, 5));

        cancel(asCustomer(registerCustomer()), id).andExpect(status().isForbidden());

        assertThat(standingOrderRepository.findById(id).orElseThrow().getCancelledAt()).isNull();
    }

    @Test
    void cancel_unknownId_asAdmin_returns404() throws Exception {
        cancel(asAdmin(), Long.MAX_VALUE).andExpect(status().isNotFound());
    }

    // The Location of the 201 is a URL the client can fetch, with the same order in it
    @Test
    void read_location_returnsTheSameOrder() throws Exception {
        long ana = registerCustomer();
        String from = openAccount(ana);
        String to = openAccount(registerCustomer());
        MvcResult created = create(ana, from, body(to, "750.00", "Rent", 1))
                .andExpect(status().isCreated())
                .andReturn();
        String location = created.getResponse().getHeader("Location");
        String createdBody = created.getResponse().getContentAsString();

        mockMvc.perform(get(location).with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(((Number) JsonPath.read(createdBody, "$.id")).longValue()))
                .andExpect(jsonPath("$.fromIban").value(from))
                .andExpect(jsonPath("$.toIban").value(to))
                .andExpect(jsonPath("$.amount").value(750.00))
                .andExpect(jsonPath("$.dayOfMonth").value(1))
                .andExpect(jsonPath("$.nextRunOn").value((String) JsonPath.read(createdBody, "$.nextRunOn")));
    }

    @Test
    void read_asAdmin_returns200() throws Exception {
        long ana = registerCustomer();
        long id = createdId(ana, openAccount(ana), body(openAccount(registerCustomer()), "10.00", null, 5));

        read(asAdmin(), id).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
    }

    // The row stays when the order is cancelled, so its URL keeps answering, while the list shows active ones only
    @Test
    void read_cancelledOrder_returns200WithCancelledAt() throws Exception {
        long ana = registerCustomer();
        String from = openAccount(ana);
        long id = createdId(ana, from, body(openAccount(registerCustomer()), "10.00", null, 5));
        cancel(asCustomer(ana), id).andExpect(status().isNoContent());

        read(asCustomer(ana), id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cancelledAt").isNotEmpty());
        list(asCustomer(ana), from)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void read_anotherCustomerOrNoToken_returns403Or401() throws Exception {
        long ana = registerCustomer();
        long id = createdId(ana, openAccount(ana), body(openAccount(registerCustomer()), "10.00", null, 5));

        read(asCustomer(registerCustomer()), id).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/standing-orders/{id}", id)).andExpect(status().isUnauthorized());
    }

    @Test
    void read_unknownId_returns404ForAnAdminAnd403ForACustomer() throws Exception {
        read(asAdmin(), Long.MAX_VALUE).andExpect(status().isNotFound());
        read(asCustomer(registerCustomer()), Long.MAX_VALUE).andExpect(status().isForbidden());
    }

    private ResultActions read(RequestPostProcessor caller, long id) throws Exception {
        return mockMvc.perform(get("/api/standing-orders/{id}", id).with(caller));
    }

    // The first date on or after today whose day is dayOfMonth, the rule the spec gives
    private static LocalDate expectedNextRun(int dayOfMonth) {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        return today.getDayOfMonth() <= dayOfMonth
                ? today.withDayOfMonth(dayOfMonth)
                : today.plusMonths(1).withDayOfMonth(dayOfMonth);
    }

    private static String body(String toIban, String amount, String description, int dayOfMonth) {
        return """
                {"toIban": "%s", "amount": %s, "description": %s, "dayOfMonth": %d}
                """.formatted(toIban, amount, description == null ? "null" : "\"" + description + "\"", dayOfMonth);
    }

    private ResultActions create(long customerId, String iban, String body) throws Exception {
        return mockMvc.perform(post("/api/accounts/{iban}/standing-orders", iban)
                .with(asCustomer(customerId))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private long createdId(long customerId, String iban, String body) throws Exception {
        MvcResult result = create(customerId, iban, body).andExpect(status().isCreated()).andReturn();
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
    }

    private ResultActions cancel(RequestPostProcessor caller, long id) throws Exception {
        return mockMvc.perform(delete("/api/standing-orders/{id}", id).with(caller));
    }

    private ResultActions list(RequestPostProcessor caller, String iban) throws Exception {
        return mockMvc.perform(get("/api/accounts/{iban}/standing-orders", iban).with(caller));
    }

    private String openAccount(long customerId) throws Exception {
        return openAccount(customerId, "EUR");
    }

    private String openAccount(long customerId, String currency) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/customers/{id}/accounts", customerId)
                        .with(asCustomer(customerId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\": \"CHECKING\", \"currency\": \"%s\"}".formatted(currency)))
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
