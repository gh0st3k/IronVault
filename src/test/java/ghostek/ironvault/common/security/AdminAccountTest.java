package ghostek.ironvault.common.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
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

    @Test
    void hasEmail_anotherEmailOrNull_isFalse() {
        assertFalse(admin.hasEmail("ana@example.com"));
        assertFalse(admin.hasEmail(null));
    }
}
