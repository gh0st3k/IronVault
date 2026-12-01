package ghostek.ironvault.common.exception;

import ghostek.ironvault.common.security.SecurityConfig;
import org.hibernate.exception.ConstraintViolationException;
import org.hibernate.exception.ConstraintViolationException.ConstraintKind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Only the web layer starts: a fake controller throws each exception and we check
// the HTTP answer the handler builds from it. No database needed.
@WebMvcTest(controllers = GlobalExceptionHandlerTest.ThrowingController.class)
@Import({GlobalExceptionHandlerTest.ThrowingController.class, SecurityConfig.class})
@ExtendWith(OutputCaptureExtension.class)
class GlobalExceptionHandlerTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void businessRuleException_returns409AsProblemDetail() throws Exception {
        mockMvc.perform(get("/test/business-rule"))
                .andExpect(status().isConflict())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.title").value("Business rule violated"))
                .andExpect(jsonPath("$.detail").value("The card is cancelled"));
    }

    @Test
    void dataIntegrityViolation_returns409WithoutSqlDetails() throws Exception {
        mockMvc.perform(get("/test/constraint/UNIQUE"))
                .andExpect(status().isConflict())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Data conflict"))
                .andExpect(content().string(not(containsString("uq_customers_document"))));
    }

    @Test
    void dataIntegrityViolation_logsConstraintNameButNotTheValues(CapturedOutput output) throws Exception {
        mockMvc.perform(get("/test/constraint/UNIQUE")).andExpect(status().isConflict());

        assertThat(output).contains("uq_customers_document").doesNotContain("12345678Z");
    }

    // A NOT NULL or CHECK failure in the database means our own validation let bad data through
    @ParameterizedTest
    @CsvSource({"UNIQUE, 409", "FOREIGN_KEY, 409", "NOT_NULL, 500", "CHECK, 500"})
    void constraintViolation_isConflictOnlyForUniqueAndForeignKey(ConstraintKind kind, int expectedStatus)
            throws Exception {
        mockMvc.perform(get("/test/constraint/{kind}", kind))
                .andExpect(status().is(expectedStatus))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(content().string(not(containsString("12345678Z"))));
    }

    @Test
    void optimisticLockingFailure_returns409AskingToRetry() throws Exception {
        mockMvc.perform(get("/test/optimistic-lock"))
                .andExpect(status().isConflict())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Concurrent update"));
    }

    @Test
    void lockNotAcquired_returns409AskingToRetry() throws Exception {
        mockMvc.perform(get("/test/lock-not-acquired"))
                .andExpect(status().isConflict())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Concurrent update"));
    }

    @RestController
    static class ThrowingController {

        @GetMapping("/test/business-rule")
        void businessRule() {
            throw new BusinessRuleException("The card is cancelled");
        }

        // Same chain as on PostgreSQL: Spring wraps Hibernate's exception, which wraps the driver's,
        // and the driver message repeats the values (UNIQUE is two registrations with the same document)
        @GetMapping("/test/constraint/{kind}")
        void constraint(@PathVariable ConstraintKind kind) {
            SQLException driver = new SQLException("""
                    ERROR: duplicate key value violates unique constraint "uq_customers_document"
                      Detail: Key (document_number)=(12345678Z) already exists.""", "23505");
            throw new DataIntegrityViolationException("could not execute statement",
                    new ConstraintViolationException("could not execute statement", driver,
                            kind, "uq_customers_document"));
        }

        // What Hibernate throws when two transactions update the same @Version row
        @GetMapping("/test/optimistic-lock")
        void optimisticLock() {
            throw new ObjectOptimisticLockingFailureException("Account", 1L);
        }

        // What Spring throws when PostgreSQL detects a deadlock or a lock wait runs out
        @GetMapping("/test/lock-not-acquired")
        void lockNotAcquired() {
            throw new CannotAcquireLockException("deadlock detected");
        }
    }
}
