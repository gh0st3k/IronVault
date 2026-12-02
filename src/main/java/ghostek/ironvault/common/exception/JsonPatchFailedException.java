package ghostek.ironvault.common.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

// RFC 5789: a well written patch that does not fit the current state of the resource (a path that does
// not exist, a failed test) is a 409 Conflict. As an ErrorResponseException it carries its own ProblemDetail,
// like the course's SaldoInsuficienteException, and ResponseEntityExceptionHandler sends it as it is
public class JsonPatchFailedException extends ErrorResponseException {

    public JsonPatchFailedException(String detail) {
        super(HttpStatus.CONFLICT, asProblemDetail(detail), null);
    }

    private static ProblemDetail asProblemDetail(String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, detail);
        problem.setTitle("Patch cannot be applied");
        return problem;
    }
}
