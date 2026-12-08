package ghostek.ironvault.demo;

import ghostek.ironvault.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The demo profile loads its data at startup, through the services. These tests read the database directly
// to check that the data obeys the same rules as anything a customer does
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("demo")
@Import(TestcontainersConfiguration.class)
class DemoDataTest {

    private static final String DEMO = "%@ironvault.example";

    @Autowired
    private DemoData demoData;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MockMvc mockMvc;

    @Test
    void demo_createsThreeCustomersFiveAccountsAndTwoCards() {
        assertThat(count("select count(*) from customers where email like ?")).isEqualTo(3);
        assertThat(count("""
                select count(*) from accounts a join customers c on c.id = a.customer_id where c.email like ?
                """)).isEqualTo(5);
        assertThat(count("""
                select count(*) from cards k join accounts a on a.id = k.account_id
                join customers c on c.id = a.customer_id where c.email like ?
                """)).isEqualTo(2);
    }

    // Each balance is what its ledger says: the balance after the last movement, and the sum of the
    // movements in minus the ones out
    @Test
    void demo_everyBalanceMatchesItsLedger() {
        List<Map<String, Object>> accounts = jdbc.queryForList("""
                select a.balance,
                       (select t.balance_after from transactions t where t.account_id = a.id
                        order by t.id desc limit 1) as last_balance_after,
                       (select coalesce(sum(case when t.type in ('DEPOSIT', 'TRANSFER_IN') then t.amount
                                                 else -t.amount end), 0)
                        from transactions t where t.account_id = a.id) as ledger_sum
                from accounts a join customers c on c.id = a.customer_id where c.email like ?
                """, DEMO);

        assertThat(accounts).hasSize(5);
        for (Map<String, Object> account : accounts) {
            BigDecimal balance = (BigDecimal) account.get("balance");
            assertThat(balance).isPositive();
            assertThat(balance).isEqualByComparingTo((BigDecimal) account.get("last_balance_after"));
            assertThat(balance).isEqualByComparingTo((BigDecimal) account.get("ledger_sum"));
        }
    }

    @Test
    void demo_everyTransferHasBothLegs() {
        long transfers = jdbc.queryForObject("select count(*) from transfers", Long.class);
        assertThat(transfers).isGreaterThanOrEqualTo(5);
        assertThat(jdbc.queryForObject("""
                select count(*) from transfers r
                where (select count(*) from transactions t where t.transfer_id = r.id) <> 2
                """, Long.class)).isZero();
    }

    // Movements and transfers spread over the last month, in the order they were made
    @Test
    void demo_movementsSpanTheLastMonthInOrder() {
        Long days = jdbc.queryForObject(
                "select extract(day from max(created_at) - min(created_at))::bigint from transactions", Long.class);
        assertThat(days).isGreaterThan(20);
        assertThat(jdbc.queryForObject("""
                select count(*) from transactions a join transactions b on b.id > a.id
                where b.created_at < a.created_at
                """, Long.class)).isZero();
        assertThat(jdbc.queryForObject("""
                select count(*) from transfers r join transactions t on t.transfer_id = r.id
                where t.created_at <> r.created_at
                """, Long.class)).isZero();
    }

    // The audit lines are written after the commit with the current time: the loader dates them like their transfer
    @Test
    void demo_auditLinesCarryTheDatesOfTheirTransfers() {
        long transfers = jdbc.queryForObject("select count(*) from transfers", Long.class);
        assertThat(jdbc.queryForObject("select count(*) from audit_log", Long.class)).isEqualTo(transfers);
        assertThat(jdbc.queryForObject("""
                select count(*) from audit_log a join transfers r on r.id = a.transfer_id
                where a.completed_at <> r.created_at or a.recorded_at <> r.created_at
                """, Long.class)).isZero();
    }

    // Without DEMO_PASSWORD the logins in the README work
    @Test
    void demo_withoutDemoPassword_customersLogInWithTheReadmePassword() throws Exception {
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\": \"%s\", \"password\": \"IronVault-Demo-26\"}"
                                .formatted(DemoData.ANA_EMAIL)))
                .andExpect(status().isOk());
    }

    @Test
    void demo_runAgain_addsNothing() throws Exception {
        long before = jdbc.queryForObject("select count(*) from transactions", Long.class);

        demoData.run(null);

        assertThat(jdbc.queryForObject("select count(*) from transactions", Long.class)).isEqualTo(before);
        assertThat(count("select count(*) from customers where email like ?")).isEqualTo(3);
    }

    // A database someone used before: Ana is not found by her email, but her document is taken. The loader must
    // leave that database alone instead of stopping the application on the duplicate document
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void demo_onADatabaseWithOtherCustomers_loadsNothingAndDoesNotFail(CapturedOutput output) throws Exception {
        long before = jdbc.queryForObject("select count(*) from transactions", Long.class);
        jdbc.update("update customers set email = 'ana.dev@example.com' where email = ?", DemoData.ANA_EMAIL);
        try {
            demoData.run(null);

            assertThat(jdbc.queryForObject("select count(*) from transactions", Long.class)).isEqualTo(before);
            assertThat(count("select count(*) from customers where email like ?")).isEqualTo(2);
            assertThat(output).contains("Demo data not loaded", "docker compose --profile app down -v");
        } finally {
            jdbc.update("update customers set email = ? where email = 'ana.dev@example.com'", DemoData.ANA_EMAIL);
        }
    }

    private long count(String sql) {
        return jdbc.queryForObject(sql, Long.class, DEMO);
    }
}
