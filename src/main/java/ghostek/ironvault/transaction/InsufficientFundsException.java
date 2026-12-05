package ghostek.ironvault.transaction;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

import java.math.BigDecimal;

// Built like the course's SaldoInsuficienteException (page 17): an ErrorResponseException carries its own
// ProblemDetail, so the error handler answers it as it is. 422: the request is well formed, but the account
// cannot pay it. UNPROCESSABLE_CONTENT is the RFC 9110 name of the course's UNPROCESSABLE_ENTITY
public class InsufficientFundsException extends ErrorResponseException {

    public InsufficientFundsException(String iban, BigDecimal balance) {
        super(HttpStatus.UNPROCESSABLE_CONTENT, asProblemDetail(iban, balance), null);
    }

    private static ProblemDetail asProblemDetail(String iban, BigDecimal balance) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT,
                "Account " + iban + " does not have enough money for this movement");
        problem.setTitle("Insufficient funds");
        // An extra member of the problem: the client shows how much there is without another request
        problem.setProperty("balance", balance);
        return problem;
    }
}
