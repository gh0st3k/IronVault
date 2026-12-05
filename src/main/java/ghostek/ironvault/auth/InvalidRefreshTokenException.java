package ghostek.ironvault.auth;

import org.springframework.security.core.AuthenticationException;

// Missing, unknown, expired, reused or revoked refresh token, or a customer who can no longer log in. The
// client only learns that the session ended (401); the reason stays in the message for the logs
public class InvalidRefreshTokenException extends AuthenticationException {

    public InvalidRefreshTokenException(String message) {
        super(message);
    }
}
