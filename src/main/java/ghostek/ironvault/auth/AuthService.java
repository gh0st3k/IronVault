package ghostek.ironvault.auth;

import ghostek.ironvault.auth.dto.LoginRequest;
import ghostek.ironvault.auth.dto.TokenResponse;
import ghostek.ironvault.common.exception.ResourceNotFoundException;
import ghostek.ironvault.common.security.AdminAccount;
import ghostek.ironvault.customer.Customer;
import ghostek.ironvault.customer.CustomerService;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final CustomerService customerService;

    public AuthService(AuthenticationManager authenticationManager, JwtService jwtService,
                       RefreshTokenService refreshTokenService, CustomerService customerService) {
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
        this.refreshTokenService = refreshTokenService;
        this.customerService = customerService;
    }

    // As in course page 26: the AuthenticationManager calls LoginUserDetailsService, checks the Argon2id
    // hash and refuses a disabled (closed) customer. Any failure is an AuthenticationException, answered 401
    public LoginResult login(LoginRequest request) {
        Authentication auth = authenticate(request);

        // ROLE_CUSTOMER -> CUSTOMER: the token carries the plain role names. Only the ROLE_ authorities are
        // roles: Spring Security 7 also adds FACTOR_PASSWORD (which factor proved who you are, for
        // multi-factor login), which does not belong in the roles claim
        List<String> roles = auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(authority -> authority.startsWith("ROLE_"))
                .map(authority -> authority.substring("ROLE_".length()))
                .toList();

        // auth.getName() is the customer id, or "admin" for the admin (see LoginUserDetailsService)
        return session(auth.getName(), roles, refreshTokenService.issue(auth.getName()));
    }

    // A new access token for the refresh token's subject, and the next refresh token. The roles are worked
    // out again rather than stored, so a customer closed since the login cannot come back.
    // Deliberately not one transaction: the rotation commits on its own, and a refusal then ends the session in
    // another one. Inside a single transaction, getById failing would mark it rollback-only and turn the 401
    // into a 500
    public LoginResult refresh(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new InvalidRefreshTokenException("No refresh token");
        }
        RefreshTokenService.Rotation rotation = refreshTokenService.rotate(refreshToken);
        List<String> roles;
        try {
            roles = rolesOf(rotation.subject());
        } catch (InvalidRefreshTokenException e) {
            // Closed or unknown customer: end the session rather than leave the new token alive
            refreshTokenService.revoke(rotation.refreshToken());
            throw e;
        }
        return session(rotation.subject(), roles, rotation.refreshToken());
    }

    // Without a cookie there is no session on the server to end
    public void logout(String refreshToken) {
        if (refreshToken != null && !refreshToken.isBlank()) {
            refreshTokenService.revoke(refreshToken);
        }
    }

    private List<String> rolesOf(String subject) {
        if (AdminAccount.USERNAME.equals(subject)) {
            return List.of("ADMIN");
        }
        Customer customer;
        try {
            customer = customerService.getById(Long.valueOf(subject));
        } catch (NumberFormatException | ResourceNotFoundException e) {
            throw new InvalidRefreshTokenException("Refresh token for an unknown subject");
        }
        if (customer.isClosed()) {
            throw new InvalidRefreshTokenException("Customer " + subject + " is closed");
        }
        return List.of("CUSTOMER");
    }

    private LoginResult session(String subject, List<String> roles, String refreshToken) {
        String accessToken = jwtService.generateToken(subject, roles);
        return new LoginResult(new TokenResponse(accessToken, "Bearer", JwtService.ACCESS_TOKEN_TTL.toSeconds()),
                refreshToken);
    }

    // A failure while looking the customer up (the database is down, say) reaches us as an
    // InternalAuthenticationServiceException, which is also an AuthenticationException. It is not a wrong
    // password, so the real cause is thrown instead: the client gets a 500 and the error is logged, rather than
    // a 401 that would hide the outage
    private Authentication authenticate(LoginRequest request) {
        try {
            return authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(request.email(), request.password()));
        } catch (InternalAuthenticationServiceException e) {
            if (e.getCause() instanceof RuntimeException cause) {
                throw cause;
            }
            throw new IllegalStateException("Login failed for a reason other than the credentials", e);
        }
    }
}
