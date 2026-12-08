package ghostek.ironvault.transaction;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.Account;
import ghostek.ironvault.account.AccountRepository;
import ghostek.ironvault.account.AccountStatus;
import ghostek.ironvault.account.Iban;
import ghostek.ironvault.card.CardRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.util.List;
import java.util.ArrayList;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// POST /api/transfers through the whole application against a real PostgreSQL. @RecordApplicationEvents keeps
// the events published during each test, so the TransferCompleted contract is checked too
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@RecordApplicationEvents
class TransferApiTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private TransferRepository transferRepository;

    @Autowired
    private CardRepository cardRepository;

    @Autowired
    private ApplicationEvents events;

    // Ledger rows point to transfers and accounts, transfers to accounts: delete in that order
    @AfterEach
    void deleteMoney() {
        transactionRepository.deleteAll();
        transferRepository.deleteAll();
        cardRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void transfer_valid_returns201MovesTheMoneyAndWritesBothLegs() throws Exception {
        long ana = registerCustomer();
        long bea = registerCustomer();
        String from = openAccount(ana, "EUR");
        String to = openAccount(bea, "EUR");
        deposit(ana, from, "100.00");

        MvcResult result = transfer(asCustomer(ana), UUID.randomUUID(), from, to, "40.00", "Dinner")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fromIban").value(from))
                .andExpect(jsonPath("$.toIban").value(to))
                .andExpect(jsonPath("$.amount").value(40.00))
                .andExpect(jsonPath("$.currency").value("EUR"))
                .andExpect(jsonPath("$.description").value("Dinner"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andReturn();

        long id = idOf(result);
        assertThat(result.getResponse().getHeader("Location")).endsWith("/api/transfers/" + id);
        assertThat(balanceOf(from)).isEqualByComparingTo("60.00");
        assertThat(balanceOf(to)).isEqualByComparingTo("40.00");

        List<Transaction> legs = transactionRepository.findAll().stream()
                .filter(t -> Long.valueOf(id).equals(t.getTransferId()))
                .toList();
        assertThat(legs).extracting(Transaction::getType)
                .containsExactlyInAnyOrder(TransactionType.TRANSFER_OUT, TransactionType.TRANSFER_IN);
        assertThat(legs).filteredOn(t -> t.getType() == TransactionType.TRANSFER_OUT)
                .singleElement()
                .satisfies(out -> {
                    assertThat(out.getCounterpartyIban()).isEqualTo(to);
                    assertThat(out.getBalanceAfter()).isEqualByComparingTo("60.00");
                });
        assertThat(legs).filteredOn(t -> t.getType() == TransactionType.TRANSFER_IN)
                .singleElement()
                .satisfies(in -> {
                    assertThat(in.getCounterpartyIban()).isEqualTo(from);
                    assertThat(in.getBalanceAfter()).isEqualByComparingTo("40.00");
                });
    }

    // The contract with notifications and the audit log: one event per completed transfer
    @Test
    void transfer_valid_publishesOneTransferCompleted() throws Exception {
        long ana = registerCustomer();
        long bea = registerCustomer();
        String from = openAccount(ana, "EUR");
        String to = openAccount(bea, "EUR");
        deposit(ana, from, "100.00");

        long id = idOf(transfer(asCustomer(ana), UUID.randomUUID(), from, to, "25.00", null)
                .andExpect(status().isCreated()).andReturn());

        assertThat(events.stream(TransferCompleted.class)).singleElement().satisfies(event -> {
            assertThat(event.transferId()).isEqualTo(id);
            assertThat(event.fromIban()).isEqualTo(from);
            assertThat(event.toIban()).isEqualTo(to);
            assertThat(event.fromCustomerId()).isEqualTo(ana);
            assertThat(event.toCustomerId()).isEqualTo(bea);
            assertThat(event.amount()).isEqualByComparingTo("25.00");
            assertThat(event.completedAt()).isNotNull();
        });
    }

    // A client that did not get the answer (timeout, lost connection) sends the same request again with the
    // same key: it gets the original transfer back and the money moves only once
    @Test
    void transfer_replayedWithTheSameKey_returnsTheOriginalAndMovesTheMoneyOnce() throws Exception {
        long ana = registerCustomer();
        long bea = registerCustomer();
        String from = openAccount(ana, "EUR");
        String to = openAccount(bea, "EUR");
        deposit(ana, from, "100.00");
        UUID key = UUID.randomUUID();

        long first = idOf(transfer(asCustomer(ana), key, from, to, "30.00", null)
                .andExpect(status().isCreated()).andReturn());
        MvcResult again = transfer(asCustomer(ana), key, from, to, "30.00", null)
                .andExpect(status().isCreated())
                .andReturn();

        assertThat(idOf(again)).isEqualTo(first);
        assertThat(again.getResponse().getHeader("Location")).endsWith("/api/transfers/" + first);
        assertThat(balanceOf(from)).isEqualByComparingTo("70.00");
        assertThat(balanceOf(to)).isEqualByComparingTo("30.00");
        assertThat(transferRepository.count()).isEqualTo(1);
        assertThat(events.stream(TransferCompleted.class)).hasSize(1);
    }

    // A retry that arrives while the first request is still running: whichever loses the race on the UNIQUE
    // key gets the transfer the other one made, so both answers are the same 201 and the money moves once
    @Test
    void transfer_sameKeyTwiceAtTheSameTime_bothGetTheSameTransfer() throws Exception {
        long ana = registerCustomer();
        long bea = registerCustomer();
        String from = openAccount(ana, "EUR");
        String to = openAccount(bea, "EUR");
        deposit(ana, from, "100.00");
        UUID key = UUID.randomUUID();

        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            List<Future<MvcResult>> answers = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                answers.add(pool.submit(() -> {
                    start.await();
                    return transfer(asCustomer(ana), key, from, to, "30.00", null).andReturn();
                }));
            }
            start.countDown();
            MvcResult first = answers.get(0).get();
            MvcResult second = answers.get(1).get();

            assertThat(first.getResponse().getStatus()).isEqualTo(201);
            assertThat(second.getResponse().getStatus()).isEqualTo(201);
            assertThat(idOf(first)).isEqualTo(idOf(second));
        }
        assertThat(transferRepository.count()).isEqualTo(1);
        assertThat(balanceOf(from)).isEqualByComparingTo("70.00");
    }

    // The same key for a different transfer is a client bug: refuse it instead of guessing which one was meant
    @Test
    void transfer_sameKeyWithAnotherAmount_returns422AndMovesNothingMore() throws Exception {
        long ana = registerCustomer();
        long bea = registerCustomer();
        String from = openAccount(ana, "EUR");
        String to = openAccount(bea, "EUR");
        deposit(ana, from, "100.00");
        UUID key = UUID.randomUUID();
        transfer(asCustomer(ana), key, from, to, "30.00", null).andExpect(status().isCreated());

        transfer(asCustomer(ana), key, from, to, "31.00", null)
                .andExpect(status().isUnprocessableContent())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Idempotency key already used"));

        assertThat(balanceOf(from)).isEqualByComparingTo("70.00");
        assertThat(transferRepository.count()).isEqualTo(1);
    }

    // A key belongs to its source account (#375): another customer who sends the same key from their own account
    // makes their own transfer, and cannot spend a key the bank or someone else will use
    @Test
    void transfer_sameKeyFromAnotherAccount_isAnotherTransfer() throws Exception {
        long ana = registerCustomer();
        long bea = registerCustomer();
        String anaAccount = openAccount(ana, "EUR");
        String beaAccount = openAccount(bea, "EUR");
        deposit(ana, anaAccount, "100.00");
        deposit(bea, beaAccount, "100.00");
        UUID key = UUID.randomUUID();
        transfer(asCustomer(bea), key, beaAccount, anaAccount, "5.00", null).andExpect(status().isCreated());

        transfer(asCustomer(ana), key, anaAccount, beaAccount, "30.00", null).andExpect(status().isCreated());

        assertThat(transferRepository.count()).isEqualTo(2);
        assertThat(balanceOf(anaAccount)).isEqualByComparingTo("75.00");
        assertThat(balanceOf(beaAccount)).isEqualByComparingTo("125.00");
    }

    @Test
    void transfer_moreThanTheBalance_returns422ChangesNothingAndAnnouncesNothing() throws Exception {
        long ana = registerCustomer();
        long bea = registerCustomer();
        String from = openAccount(ana, "EUR");
        String to = openAccount(bea, "EUR");
        deposit(ana, from, "10.00");

        transfer(asCustomer(ana), UUID.randomUUID(), from, to, "10.01", null)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.title").value("Insufficient funds"))
                .andExpect(jsonPath("$.balance").value(10.00));

        assertThat(balanceOf(from)).isEqualByComparingTo("10.00");
        assertThat(balanceOf(to)).isEqualByComparingTo("0");
        assertThat(transferRepository.count()).isZero();
        assertThat(events.stream(TransferCompleted.class)).isEmpty();
    }

    @Test
    void transfer_toTheSameAccount_returns400() throws Exception {
        long ana = registerCustomer();
        String from = openAccount(ana, "EUR");
        deposit(ana, from, "10.00");

        transfer(asCustomer(ana), UUID.randomUUID(), from, from, "1.00", null)
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));

        assertThat(transferRepository.count()).isZero();
    }

    @Test
    void transfer_toAnInvalidIban_returns400() throws Exception {
        long ana = registerCustomer();
        String from = openAccount(ana, "EUR");
        deposit(ana, from, "10.00");

        transfer(asCustomer(ana), UUID.randomUUID(), from, "ES0000000000000000000000", "1.00", null)
                .andExpect(status().isBadRequest());

        assertThat(balanceOf(from)).isEqualByComparingTo("10.00");
    }

    // A valid IBAN of our bank that no account has
    @Test
    void transfer_toAnUnknownAccount_returns404() throws Exception {
        long ana = registerCustomer();
        String from = openAccount(ana, "EUR");
        deposit(ana, from, "10.00");

        transfer(asCustomer(ana), UUID.randomUUID(), from, Iban.generate(9_999_999_999L), "1.00", null)
                .andExpect(status().isNotFound());

        assertThat(balanceOf(from)).isEqualByComparingTo("10.00");
    }

    @Test
    void transfer_betweenCurrencies_returns409() throws Exception {
        long ana = registerCustomer();
        long bea = registerCustomer();
        String from = openAccount(ana, "EUR");
        String to = openAccount(bea, "USD");
        deposit(ana, from, "10.00");

        transfer(asCustomer(ana), UUID.randomUUID(), from, to, "1.00", null)
                .andExpect(status().isConflict());

        assertThat(balanceOf(from)).isEqualByComparingTo("10.00");
    }

    @Test
    void transfer_toAFrozenAccount_returns409() throws Exception {
        long ana = registerCustomer();
        long bea = registerCustomer();
        String from = openAccount(ana, "EUR");
        String to = openAccount(bea, "EUR");
        deposit(ana, from, "10.00");
        setStatus(to, AccountStatus.FROZEN);

        transfer(asCustomer(ana), UUID.randomUUID(), from, to, "1.00", null)
                .andExpect(status().isConflict());

        assertThat(balanceOf(from)).isEqualByComparingTo("10.00");
    }

    @Test
    void transfer_withoutIdempotencyKey_returns400() throws Exception {
        long ana = registerCustomer();
        long bea = registerCustomer();
        String from = openAccount(ana, "EUR");
        String to = openAccount(bea, "EUR");
        deposit(ana, from, "10.00");

        mockMvc.perform(transferRequest(asCustomer(ana), from, to, "1.00", null))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(transferRequest(asCustomer(ana), from, to, "1.00", null)
                        .header("Idempotency-Key", "not-a-uuid"))
                .andExpect(status().isBadRequest());

        assertThat(transferRepository.count()).isZero();
    }

    // Only the owner of the source account moves its money (#55); the destination can be anyone's
    @Test
    void transfer_fromAnotherCustomersAccountOrAsAdmin_returns403AndChangesNothing() throws Exception {
        long ana = registerCustomer();
        long bea = registerCustomer();
        String from = openAccount(ana, "EUR");
        String to = openAccount(bea, "EUR");
        deposit(ana, from, "10.00");

        transfer(asCustomer(bea), UUID.randomUUID(), from, to, "1.00", null).andExpect(status().isForbidden());
        transfer(asAdmin(), UUID.randomUUID(), from, to, "1.00", null).andExpect(status().isForbidden());

        assertThat(balanceOf(from)).isEqualByComparingTo("10.00");
        assertThat(balanceOf(to)).isEqualByComparingTo("0");
    }

    // Ten transfers of 20.00 at the same moment from an account with 100.00. Each one reads the balance,
    // checks it and writes; @Version lets only one writer per version through, the others get 409. Whatever
    // the interleaving: the balance never goes below zero, no money appears or disappears, and no request
    // ends in a 500
    @Test
    void transfer_tenAtTheSameTime_neverOverdrawsAndConservesTheMoney() throws Exception {
        long ana = registerCustomer();
        long bea = registerCustomer();
        String from = openAccount(ana, "EUR");
        String to = openAccount(bea, "EUR");
        deposit(ana, from, "100.00");

        int parallel = 10;
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> answers = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(parallel)) {
            for (int i = 0; i < parallel; i++) {
                answers.add(pool.submit(() -> {
                    start.await();
                    return transfer(asCustomer(ana), UUID.randomUUID(), from, to, "20.00", null)
                            .andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> answer : answers) {
                statuses.add(answer.get());
            }

            assertThat(statuses).allMatch(code -> code == 201 || code == 409 || code == 422);
            long done = statuses.stream().filter(code -> code == 201).count();
            assertThat(done).isBetween(1L, 5L);
            assertThat(balanceOf(from)).isEqualByComparingTo(new BigDecimal("100.00")
                    .subtract(new BigDecimal("20.00").multiply(BigDecimal.valueOf(done))));
            assertThat(balanceOf(from).add(balanceOf(to))).isEqualByComparingTo("100.00");
            assertThat(transferRepository.count()).isEqualTo(done);
        }
    }

    // Both sides may read a transfer, and an admin; anyone else gets 403 even for an id that does not exist
    @Test
    void getTransfer_eitherSideOrAdmin_returns200_otherCustomer403_unknownAsAdmin404() throws Exception {
        long ana = registerCustomer();
        long bea = registerCustomer();
        long eve = registerCustomer();
        String from = openAccount(ana, "EUR");
        String to = openAccount(bea, "EUR");
        deposit(ana, from, "10.00");
        long id = idOf(transfer(asCustomer(ana), UUID.randomUUID(), from, to, "5.00", null)
                .andExpect(status().isCreated()).andReturn());

        for (RequestPostProcessor reader : List.of(asCustomer(ana), asCustomer(bea), asAdmin())) {
            mockMvc.perform(get("/api/transfers/{id}", id).with(reader))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(id))
                    .andExpect(jsonPath("$.fromIban").value(from));
        }
        mockMvc.perform(get("/api/transfers/{id}", id).with(asCustomer(eve)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/transfers/{id}", Long.MAX_VALUE).with(asCustomer(eve)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/transfers/{id}", Long.MAX_VALUE).with(asAdmin()))
                .andExpect(status().isNotFound());
    }

    private ResultActions transfer(RequestPostProcessor who, UUID key, String from, String to, String amount,
                                   String description) throws Exception {
        return mockMvc.perform(transferRequest(who, from, to, amount, description)
                .header("Idempotency-Key", key.toString()));
    }

    private MockHttpServletRequestBuilder transferRequest(RequestPostProcessor who, String from, String to,
                                                          String amount, String description) {
        String body = description == null
                ? "{\"fromIban\": \"%s\", \"toIban\": \"%s\", \"amount\": %s}".formatted(from, to, amount)
                : "{\"fromIban\": \"%s\", \"toIban\": \"%s\", \"amount\": %s, \"description\": \"%s\"}"
                        .formatted(from, to, amount, description);
        return post("/api/transfers")
                .with(who)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private static long idOf(MvcResult result) throws Exception {
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
    }

    private BigDecimal balanceOf(String iban) {
        return accountRepository.findByIban(iban).map(Account::getBalance).orElseThrow();
    }

    private void setStatus(String iban, AccountStatus status) {
        Account account = accountRepository.findByIban(iban).orElseThrow();
        account.setStatus(status);
        accountRepository.save(account);
    }

    private void deposit(long customerId, String iban, String amount) throws Exception {
        mockMvc.perform(post("/api/accounts/{iban}/deposits", iban)
                        .with(asCustomer(customerId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": %s}".formatted(amount)))
                .andExpect(status().isCreated());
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
