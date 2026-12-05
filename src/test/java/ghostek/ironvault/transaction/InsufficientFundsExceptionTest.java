package ghostek.ironvault.transaction;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class InsufficientFundsExceptionTest {

    // The problem carries the balance, so the client can tell the customer how much is there
    @Test
    void body_is422WithTitleDetailAndTheCurrentBalance() {
        InsufficientFundsException exception =
                new InsufficientFundsException("ES9121000418450200051332", new BigDecimal("20.00"));

        ProblemDetail problem = exception.getBody();
        assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(problem.getTitle()).isEqualTo("Insufficient funds");
        assertThat(problem.getDetail()).contains("ES9121000418450200051332");
        assertThat(problem.getProperties()).containsEntry("balance", new BigDecimal("20.00"));
    }
}
