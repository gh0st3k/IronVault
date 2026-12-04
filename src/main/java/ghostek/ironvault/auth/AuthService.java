package ghostek.ironvault.auth;

import ghostek.ironvault.auth.dto.LoginRequest;
import ghostek.ironvault.auth.dto.TokenResponse;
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

    public AuthService(AuthenticationManager authenticationManager, JwtService jwtService) {
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
    }

    // As in course page 26: the AuthenticationManager calls LoginUserDetailsService, checks the Argon2id
    // hash and refuses a disabled (closed) customer. Any failure is an AuthenticationException, answered 401
    public TokenResponse login(LoginRequest request) {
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
        String token = jwtService.generateToken(auth.getName(), roles);
        return new TokenResponse(token, "Bearer", JwtService.ACCESS_TOKEN_TTL.toSeconds());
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
