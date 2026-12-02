package ghostek.ironvault.auth;

import ghostek.ironvault.auth.dto.LoginRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.InternalAuthenticationServiceException;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private AuthenticationManager authenticationManager;

    @Mock
    private JwtService jwtService;

    @InjectMocks
    private AuthService authService;

    // Spring wraps a failure while looking the user up (here, the database is down) in an
    // InternalAuthenticationServiceException. That is our failure, not wrong credentials: the real cause
    // comes out, to be answered 500 and logged, instead of "Invalid email or password"
    @Test
    void login_databaseDown_throwsTheRealCauseInsteadOfAFailedLogin() {
        DataAccessResourceFailureException databaseDown = new DataAccessResourceFailureException("Connection refused");
        when(authenticationManager.authenticate(any()))
                .thenThrow(new InternalAuthenticationServiceException("Connection refused", databaseDown));

        assertThrows(DataAccessResourceFailureException.class,
                () -> authService.login(new LoginRequest("ana@example.com", "CorrectHorse42!")));
    }
}
