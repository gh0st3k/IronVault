package ghostek.ironvault.statement;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.AccountRepository;
import ghostek.ironvault.transaction.TransactionRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockingDetails;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// At most two statements are built at the same time (#296). @MockitoSpyBean wraps the real calculator; each
// fill counts itself in, waits on a latch the test holds closed, and then computes the month for real
@SpringBootTest(properties = {"app.statements.delay=0s", "app.statements.max-concurrent=2"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class StatementConcurrencyTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoSpyBean
    private StatementCalculator statementCalculator;

    // The cleanup job calls the calculator, so in this context the spy, on the scheduler's thread, and its first
    // run starts with the context. Mockito keeps the stubbing in progress on the mock, not per thread: a call from
    // that thread while the test stubs fill broke the stubbing now and then (UnfinishedStubbingException, #393).
    // A mock in its place runs on schedule and does nothing, so only this test's requests reach the spy
    @MockitoBean
    private StatementCleanupJob statementCleanupJob;

    @Autowired
    private StatementRepository statementRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private AccountRepository accountRepository;

    // Statements and movements point to accounts, so they go first
    @AfterEach
    void deleteAll() {
        statementRepository.deleteAll();
        transactionRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void fourRequests_buildAtMostTwoAtOnce_andAllEndReady() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger inProgress = new AtomicInteger();
        AtomicInteger mostAtOnce = new AtomicInteger();
        // The calculator sits behind the proxies of @Transactional and @ConcurrencyLimit, and the spy is the object
        // behind them, so the limit is already applied when this answer runs
        StatementCalculator spy = AopTestUtils.getUltimateTargetObject(statementCalculator);
        assertThat(mockingDetails(spy).getInvocations()).as("nothing else has called the calculator").isEmpty();
        doAnswer(invocation -> {
            mostAtOnce.accumulateAndGet(inProgress.incrementAndGet(), Math::max);
            try {
                release.await(10, TimeUnit.SECONDS);
                return invocation.callRealMethod();
            } finally {
                inProgress.decrementAndGet();
            }
        }).when(spy).fill(any());

        long ana = registerCustomer();
        String iban = openAccount(ana);
        // Four different months: a request for a month still PENDING would get that same statement back
        YearMonth thisMonth = YearMonth.now(ZoneOffset.UTC);
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            ids.add(request(ana, iban, thisMonth.minusMonths(i)));
        }

        // Two get in; the other two wait for a free place. Give them time to try
        waitUntil(() -> inProgress.get() == 2);
        Thread.sleep(500);
        assertThat(inProgress.get()).isEqualTo(2);

        release.countDown();
        waitUntil(() -> ids.stream().allMatch(id ->
                statementRepository.findById(id).orElseThrow().getStatus() == StatementStatus.READY));
        assertThat(mostAtOnce.get()).isEqualTo(2);
    }

    private long request(long customerId, String iban, YearMonth month) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/accounts/{iban}/statements", iban)
                        .param("month", month.toString())
                        .with(asCustomer(customerId)))
                .andExpect(status().isAccepted())
                .andReturn();
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
    }

    // Checks every 50 ms, for 10 s at most
    private static void waitUntil(BooleanSupplier condition) throws InterruptedException {
        for (int attempt = 0; attempt < 200; attempt++) {
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("The condition never became true");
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
