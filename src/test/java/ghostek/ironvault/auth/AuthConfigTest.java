package ghostek.ironvault.auth;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// The order of the checks at login: password first, account state after
class AuthConfigTest {

    private static final UserDetails CLOSED_CUSTOMER =
            User.withUsername("7").password("argon2-hash").roles("CUSTOMER").disabled(true).build();

    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final AuthenticationManager manager =
            new AuthConfig().authenticationManager(email -> CLOSED_CUSTOMER, passwordEncoder);

    // The hash is checked even for a closed customer, so the answer takes as long as for anyone else
    @Test
    void closedCustomer_wrongPassword_isCheckedLikeAnyOther() {
        when(passwordEncoder.matches("WrongHorse42!", "argon2-hash")).thenReturn(false);

        assertThrows(BadCredentialsException.class, () -> manager.authenticate(
                new UsernamePasswordAuthenticationToken("ana@example.com", "WrongHorse42!")));
        verify(passwordEncoder).matches("WrongHorse42!", "argon2-hash");
    }

    @Test
    void closedCustomer_rightPassword_isStillRefused() {
        when(passwordEncoder.matches("CorrectHorse42!", "argon2-hash")).thenReturn(true);

        assertThrows(DisabledException.class, () -> manager.authenticate(
                new UsernamePasswordAuthenticationToken("ana@example.com", "CorrectHorse42!")));
    }
}
