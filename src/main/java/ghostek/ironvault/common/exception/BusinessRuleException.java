package ghostek.ironvault.common.exception;

// The request is well formed, but the current state does not allow it:
// a cancelled card, a frozen account... The handler answers 409 Conflict
public class BusinessRuleException extends RuntimeException {
    public BusinessRuleException(String message) {
        super(message);
    }
}
