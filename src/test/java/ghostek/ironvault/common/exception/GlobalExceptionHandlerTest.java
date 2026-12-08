package ghostek.ironvault.common.exception;

import ghostek.ironvault.common.security.SecurityConfig;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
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
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.sql.SQLException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Only the web layer starts: a fake controller throws each exception and we check
// the HTTP answer the handler builds from it. No database needed.
// The test controller sits behind the same security as the API. A mock user gets past it: the errors are what
// we test here, the tokens are tested in ApiSecurityTest
@WithMockUser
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

    // No @ExceptionHandler of ours: the exception carries its ProblemDetail and the base handler sends it
    @Test
    void jsonPatchFailed_returns409WithItsOwnTitle() throws Exception {
        mockMvc.perform(get("/test/json-patch"))
                .andExpect(status().isConflict())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Patch cannot be applied"))
                .andExpect(jsonPath("$.detail").value("Nothing to patch at /phone"));
    }

    // RFC 5789: a patch that would leave the resource invalid is 422, with the same errors map as a 400
    @Test
    void invalidPatch_returns422WithTheErrors() throws Exception {
        mockMvc.perform(get("/test/invalid-patch"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Invalid patch"))
                .andExpect(jsonPath("$.errors.email").value("Please provide a valid email address"));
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

    // Any exception no other handler knows: a generic problem body, and the real message only in the log
    @Test
    void unexpectedException_returns500ProblemWithoutInternals(CapturedOutput output) throws Exception {
        mockMvc.perform(get("/test/unexpected"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.title").value("Internal server error"))
                .andExpect(jsonPath("$.detail").value("Unexpected error"))
                .andExpect(content().string(not(containsString("secret table name"))))
                .andExpect(content().string(not(containsString("IllegalStateException"))));
        assertThat(output).contains("Unexpected error", "secret table name");
    }

    // Spring Security's own exceptions must go on to its filter: 403 and 401 stay what they were
    @Test
    void accessDenied_isNotSwallowed_staysForbidden() throws Exception {
        mockMvc.perform(get("/test/access-denied")).andExpect(status().isForbidden());
    }

    @Test
    void authenticationFailure_isNotSwallowed_staysUnauthorized() throws Exception {
        mockMvc.perform(get("/test/authentication")).andExpect(status().isUnauthorized());
    }

    // Exceptions the base class already maps keep their status
    @Test
    void methodNotAllowed_keepsItsStatus() throws Exception {
        mockMvc.perform(post("/test/business-rule").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void twoBrokenRulesOnOneField_areJoinedInOneMessage() throws Exception {
        mockMvc.perform(post("/test/validation").contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name", allOf(
                        containsString("Name is required"),
                        containsString("Name needs at least 3 letters"))));
    }

    // An empty name breaks both rules at once
    record NameRequest(@NotBlank(message = "Name is required")
                       @Size(min = 3, message = "Name needs at least 3 letters") String name) {
    }

    @RestController
    static class ThrowingController {

        @PostMapping("/test/validation")
        void validation(@Valid @RequestBody NameRequest request) {
        }

        @GetMapping("/test/business-rule")
        void businessRule() {
            throw new BusinessRuleException("The card is cancelled");
        }

        @GetMapping("/test/unexpected")
        void unexpected() {
            throw new IllegalStateException("secret table name");
        }

        @GetMapping("/test/access-denied")
        void accessDenied() {
            throw new AccessDeniedException("Access Denied");
        }

        @GetMapping("/test/authentication")
        void authentication() {
            throw new BadCredentialsException("Bad credentials");
        }

        @GetMapping("/test/json-patch")
        void jsonPatch() {
            throw new JsonPatchFailedException("Nothing to patch at /phone");
        }

        @GetMapping("/test/invalid-patch")
        void invalidPatch() {
            throw new InvalidPatchException("The patch would leave the customer with invalid data",
                    Map.of("email", "Please provide a valid email address"));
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
