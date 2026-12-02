package ghostek.ironvault.common.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

import java.util.Map;
import java.util.TreeMap;

// RFC 5789: a patch the server understands but that would leave the resource invalid, or that touches
// something it may not change, is 422 Unprocessable Content. errors has the same shape as in a 400:
// what is wrong -> why
public class InvalidPatchException extends ErrorResponseException {

    public InvalidPatchException(String detail, Map<String, String> errors) {
        super(HttpStatus.UNPROCESSABLE_CONTENT, asProblemDetail(detail, errors), null);
    }

    private static ProblemDetail asProblemDetail(String detail, Map<String, String> errors) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, detail);
        problem.setTitle("Invalid patch");
        // Sorted, so the same errors always come out in the same order
        problem.setProperty("errors", new TreeMap<>(errors));
        return problem;
    }
}
