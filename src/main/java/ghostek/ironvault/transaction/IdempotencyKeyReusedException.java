package ghostek.ironvault.transaction;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

import java.util.UUID;

// The same Idempotency-Key sent with a different transfer, deposit or withdrawal. 422: the request is well
// formed, but the key already names another movement, and guessing which one the client meant could move money
// twice
public class IdempotencyKeyReusedException extends ErrorResponseException {

    public IdempotencyKeyReusedException(UUID key) {
        super(HttpStatus.UNPROCESSABLE_CONTENT, asProblemDetail(key), null);
    }

    private static ProblemDetail asProblemDetail(UUID key) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT,
                "Idempotency-Key " + key + " was already used for a different request");
        problem.setTitle("Idempotency key already used");
        return problem;
    }
}
