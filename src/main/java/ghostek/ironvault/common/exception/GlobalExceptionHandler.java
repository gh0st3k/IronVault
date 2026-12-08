package ghostek.ironvault.common.exception;

import ghostek.ironvault.exchange.ExchangeProviderException;
import org.hibernate.exception.ConstraintViolationException;
import org.hibernate.exception.ConstraintViolationException.ConstraintKind;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(ResourceNotFoundException.class)
    public ProblemDetail handleResourceNotFoundException(ResourceNotFoundException e, WebRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
        problem.setTitle("Resource not found");
        return problem;
    }

    @ExceptionHandler(InvalidInputException.class)
    public ProblemDetail handleInvalidInputException(InvalidInputException e, WebRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
        problem.setTitle("Invalid input");
        return problem;
    }

    @ExceptionHandler(DuplicateResourceException.class)
    public ProblemDetail handleDuplicateResourceException(DuplicateResourceException e, WebRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
        problem.setTitle("Already registered");
        return problem;
    }

    @ExceptionHandler(BusinessRuleException.class)
    public ProblemDetail handleBusinessRuleException(BusinessRuleException e, WebRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
        problem.setTitle("Business rule violated");
        return problem;
    }

    // ?sort= names a field the entity does not have. Spring Data finds out only when it builds the query, so
    // without this it would be a 500. Its message names the entity class, so only the field goes back
    @ExceptionHandler(PropertyReferenceException.class)
    public ProblemDetail handlePropertyReferenceException(PropertyReferenceException e, WebRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "Cannot sort by '" + e.getPropertyName() + "'");
        problem.setTitle("Invalid sort");
        return problem;
    }

    // The database refused the write (a UNIQUE or foreign key constraint), usually because two
    // requests passed the service checks at the same time. The SQL message is never sent back:
    // it would show table and constraint names to the client
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail handleDataIntegrityViolation(DataIntegrityViolationException e, WebRequest request) {
        ConstraintKind kind = e.getCause() instanceof ConstraintViolationException violation
                ? violation.getKind() : ConstraintKind.OTHER;
        // Only the constraint name is logged: the database message repeats the values, like a document number
        if (kind == ConstraintKind.UNIQUE || kind == ConstraintKind.FOREIGN_KEY) {
            logger.warn("Constraint violated: " + constraintName(e));
            ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                    "The request conflicts with the data already stored");
            problem.setTitle("Data conflict");
            return problem;
        }
        // NOT NULL or CHECK failing here means our own validation let bad data through: a bug, not a conflict
        logger.error("Unexpected " + kind + " violation: " + constraintName(e));
        return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error");
    }

    // Another request got to the same rows first: @Version did not match, or the database found a
    // deadlock or a lock it could not get in time. Nothing was saved, and sending it again usually works.
    // ConcurrencyFailureException is the Spring parent of all those cases
    @ExceptionHandler(ConcurrencyFailureException.class)
    public ProblemDetail handleConcurrencyFailure(ConcurrencyFailureException e, WebRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "Another request was changing the same data at the same time, try again");
        problem.setTitle("Concurrent update");
        return problem;
    }

    // The exchange rate provider still failed after the retries. 503: the problem is on our side and
    // temporary; Retry-After says how many seconds to wait before asking again
    @ExceptionHandler(ExchangeProviderException.class)
    public ResponseEntity<ProblemDetail> handleExchangeProviderException(ExchangeProviderException e,
                                                                         WebRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "Exchange rates are not available right now");
        problem.setTitle("Service unavailable");
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER, "30")
                .body(problem);
    }

    // @Valid failed. The base class already answers 400; like the course, we add an "errors" map
    // with each wrong field and its message, so a form can show the message next to the field.
    // TreeMap keeps the fields sorted, and two broken rules on one field are joined
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
                                                                  HttpHeaders headers,
                                                                  HttpStatusCode status,
                                                                  WebRequest request) {
        Map<String, String> errors = new TreeMap<>();
        ex.getBindingResult().getFieldErrors().forEach(error -> errors.merge(
                error.getField(),
                Objects.requireNonNullElse(error.getDefaultMessage(), "is not valid"),
                (first, second) -> first + "; " + second));

        ProblemDetail problem = ex.getBody();
        problem.setTitle("Invalid request");
        problem.setDetail("Some fields are not valid");
        problem.setProperty("errors", errors);
        return handleExceptionInternal(ex, problem, headers, status, request);
    }

    // The last resort: anything no other handler knows. Handlers for a more specific exception win, so this only
    // sees what is left. The client gets a generic problem, the message and stack trace go to the log. Security's
    // exceptions are thrown again: its filter turns them into the 401 and 403 answers, and answering 500 here
    // would hide them
    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpectedException(Exception e, WebRequest request) throws Exception {
        if (e instanceof AccessDeniedException || e instanceof AuthenticationException) {
            throw e;
        }
        logger.error("Unexpected error", e);
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error");
        problem.setTitle("Internal server error");
        return problem;
    }

    // Spring wraps Hibernate's exception, which knows the constraint name without the values
    private static String constraintName(DataIntegrityViolationException e) {
        return e.getCause() instanceof ConstraintViolationException violation ? violation.getConstraintName() : "unknown";
    }
}
