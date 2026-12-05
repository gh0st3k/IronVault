package ghostek.ironvault.auth;

import ghostek.ironvault.auth.dto.LoginRequest;
import ghostek.ironvault.auth.dto.TokenResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    static final String REFRESH_COOKIE = "refresh_token";

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    // POST /api/auth/login: 200 with the access token, 401 for a wrong email or password or a closed
    // customer, 400 for a blank field. Nothing is created, so 200 and not 201. No token needed, so the API docs
    // show it without the lock (an empty @SecurityRequirements)
    // The refresh token goes in a cookie, not in the body as on page 26: HttpOnly keeps it away from any script
    // in the page, Secure from plain HTTP, SameSite=Strict from requests other sites make, and the path sends
    // it only to /api/auth, never to the rest of the API
    @PostMapping("/login")
    @SecurityRequirements
    public ResponseEntity<TokenResponse> login(@Valid @RequestBody LoginRequest request) {
        return withRefreshCookie(authService.login(request));
    }

    // POST /api/auth/refresh: no access token needed, only the cookie. 200 with a new access token and a new
    // cookie; the one sent is used up (rotation). 401 for anything else, and the cookie is cleared
    @PostMapping("/refresh")
    @SecurityRequirements
    public ResponseEntity<TokenResponse> refresh(
            @CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken) {
        return withRefreshCookie(authService.refresh(refreshToken));
    }

    // POST /api/auth/logout: ends the session on the server too and clears the cookie. 204 even without a
    // cookie: the client is logged out either way
    @PostMapping("/logout")
    @SecurityRequirements
    public ResponseEntity<Void> logout(@CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken) {
        authService.logout(refreshToken);
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, clearedCookie().toString()).build();
    }

    // More specific than the handler below, so Spring picks it for a refresh that fails
    @ExceptionHandler(InvalidRefreshTokenException.class)
    public ResponseEntity<ProblemDetail> refreshFailed(InvalidRefreshTokenException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "Log in again");
        problem.setTitle("Session ended");
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.SET_COOKIE, clearedCookie().toString())
                .body(problem);
    }

    private static ResponseEntity<TokenResponse> withRefreshCookie(LoginResult result) {
        ResponseCookie cookie = refreshCookie(result.refreshToken())
                .maxAge(RefreshTokenService.REFRESH_TOKEN_TTL)
                .build();
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, cookie.toString()).body(result.tokens());
    }

    // Same name, path and flags with Max-Age=0: the browser deletes the cookie
    private static ResponseCookie clearedCookie() {
        return refreshCookie("").maxAge(0).build();
    }

    private static ResponseCookie.ResponseCookieBuilder refreshCookie(String value) {
        return ResponseCookie.from(REFRESH_COOKIE, value)
                .httpOnly(true)
                .secure(true)
                .sameSite("Strict")
                .path("/api/auth");
    }

    // Only for this controller: a failed login (wrong password, unknown email, closed customer) gets one message
    // for every cause, so the login does not tell which emails belong to a customer. 401: not authenticated.
    // An authentication error anywhere else is left to Spring Security
    @ExceptionHandler(AuthenticationException.class)
    public ProblemDetail loginFailed(AuthenticationException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "Invalid email or password");
        problem.setTitle("Authentication failed");
        return problem;
    }
}
