package ghostek.ironvault.auth;

import ghostek.ironvault.auth.dto.LoginRequest;
import ghostek.ironvault.auth.dto.TokenResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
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
// @Tag groups the endpoints of the class under one heading in the API docs (course page 25)
@Tag(name = "Authentication", description = "Log in, renew the access token and log out")
public class AuthController {

    static final String REFRESH_COOKIE = "refresh_token";
    private static final String PROBLEM = "application/problem+json";
    private static final String COOKIE_NOTE = "refresh_token cookie: HttpOnly, Secure, SameSite=Strict, path /api/auth, "
            + "7 days. The browser stores it and sends it back by itself";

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
    @Operation(summary = "Log in",
            description = "Checks the email and password. The access token (15 minutes) comes in the body and the "
                    + "refresh token in the refresh_token cookie. A wrong email, a wrong password and a closed "
                    + "customer all get the same 401, so the login does not tell which emails exist.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Logged in",
                    headers = @Header(name = "Set-Cookie", description = COOKIE_NOTE),
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = TokenResponse.class))),
            @ApiResponse(responseCode = "400", description = "Email or password is blank",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Invalid email or password, or the customer is closed",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @PostMapping("/login")
    @SecurityRequirements
    public ResponseEntity<TokenResponse> login(@Valid @RequestBody LoginRequest request) {
        return withRefreshCookie(authService.login(request));
    }

    // POST /api/auth/refresh: no access token needed, only the cookie. 200 with a new access token and a new
    // cookie; the one sent is used up (rotation). 401 for anything else, and the cookie is cleared
    @Operation(summary = "Renew the access token",
            description = "Needs no access token, only the refresh_token cookie. The cookie is used up (rotation): "
                    + "the answer carries a new access token and a new cookie.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "New access token and new cookie",
                    headers = @Header(name = "Set-Cookie", description = COOKIE_NOTE),
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = TokenResponse.class))),
            @ApiResponse(responseCode = "401",
                    description = "Session ended: the cookie is missing, unknown, expired or already used, or the "
                            + "customer was closed. The cookie is cleared",
                    headers = @Header(name = "Set-Cookie", description = "refresh_token cleared (Max-Age=0)"),
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @PostMapping("/refresh")
    @SecurityRequirements
    public ResponseEntity<TokenResponse> refresh(
            @Parameter(description = "Refresh token set by login or by the last refresh. The browser sends it", example = "k3Jx...")
            @CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken) {
        return withRefreshCookie(authService.refresh(refreshToken));
    }

    // POST /api/auth/logout: ends the session on the server too and clears the cookie. 204 even without a
    // cookie: the client is logged out either way
    @Operation(summary = "Log out",
            description = "Revokes every refresh token of the login and clears the cookie. Works without a cookie too.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Logged out, the cookie is cleared",
                    headers = @Header(name = "Set-Cookie", description = "refresh_token cleared (Max-Age=0)"))
    })
    @PostMapping("/logout")
    @SecurityRequirements
    public ResponseEntity<Void> logout(
            @Parameter(description = "Refresh token to revoke. The browser sends it", example = "k3Jx...")
            @CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken) {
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
