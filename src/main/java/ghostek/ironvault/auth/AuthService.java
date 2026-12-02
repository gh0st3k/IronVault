package ghostek.ironvault.auth;

import ghostek.ironvault.auth.dto.LoginRequest;
import ghostek.ironvault.auth.dto.TokenResponse;
import org.springframework.security.authentication.AuthenticationManager;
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

    // As in course page 26: the AuthenticationManager calls CustomerUserDetailsService, checks the Argon2id
    // hash and refuses a disabled (closed) customer. Any failure is an AuthenticationException, answered 401
    public TokenResponse login(LoginRequest request) {
        Authentication auth = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.email(), request.password()));

        // ROLE_CUSTOMER -> CUSTOMER: the token carries the plain role names. Only the ROLE_ authorities are
        // roles: Spring Security 7 also adds FACTOR_PASSWORD (which factor proved who you are, for
        // multi-factor login), which does not belong in the roles claim
        List<String> roles = auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(authority -> authority.startsWith("ROLE_"))
                .map(authority -> authority.substring("ROLE_".length()))
                .toList();

        // auth.getName() is the customer id (see CustomerUserDetailsService)
        String token = jwtService.generateToken(auth.getName(), roles);
        return new TokenResponse(token, "Bearer", JwtService.ACCESS_TOKEN_TTL.toSeconds());
    }
}
