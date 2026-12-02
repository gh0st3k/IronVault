package ghostek.ironvault.common.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdminAccountTest {

    // The real encoder: the test proves the configured password is kept only as an Argon2id hash
    private final PasswordEncoder passwordEncoder = new SecurityConfig().passwordEncoder();

    private final AdminAccount admin = new AdminAccount("admin@ironvault.example", "Admin-Password-1", passwordEncoder);

    @Test
    void passwordHash_isAnArgon2idHashOfTheConfiguredPassword() {
        assertNotEquals("Admin-Password-1", admin.passwordHash());
        assertTrue(admin.passwordHash().startsWith("$argon2id$"));
        assertTrue(passwordEncoder.matches("Admin-Password-1", admin.passwordHash()));
    }

    // The email is compared like customers' emails are stored: trimmed and lowercase
    @Test
    void hasEmail_sameEmailWithSpacesOrCapitals_isTrue() {
        assertTrue(admin.hasEmail("admin@ironvault.example"));
        assertTrue(admin.hasEmail("  Admin@IronVault.example "));
    }

    // Spring only refuses to start when a variable is missing; an empty or trivial value must stop it too
    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void newAdminAccount_blankEmail_refusesToStart(String email) {
        assertThrows(IllegalStateException.class, () -> new AdminAccount(email, "Admin-Password-1", passwordEncoder));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "short-pass1"})
    void newAdminAccount_passwordUnder12Characters_refusesToStart(String password) {
        assertThrows(IllegalStateException.class,
                () -> new AdminAccount("admin@ironvault.example", password, passwordEncoder));
    }

    @Test
    void hasEmail_anotherEmailOrNull_isFalse() {
        assertFalse(admin.hasEmail("ana@example.com"));
        assertFalse(admin.hasEmail(null));
    }
}
