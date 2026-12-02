package ghostek.ironvault.common.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.Locale;

// The one administrator of the bank. It is not a customer: it has no row in the database, it comes from the
// ADMIN_EMAIL and ADMIN_PASSWORD environment variables. Login uses it, and registration keeps customers from
// taking its email, so it lives in common and not inside either module
@Component
public class AdminAccount {

    // The token's subject for the admin, where a customer's token carries the customer id
    public static final String USERNAME = "admin";

    private final String email;
    private final String passwordHash;

    // Longer than a customer's minimum (8): this login reaches every customer's data
    static final int MINIMUM_PASSWORD_LENGTH = 12;

    // The password is hashed once, at startup, with the same Argon2id encoder as customers' passwords, so
    // login checks it the same way and the plain text is not kept after this constructor
    public AdminAccount(@Value("${app.admin.email}") String email,
                        @Value("${app.admin.password}") String password,
                        PasswordEncoder passwordEncoder) {
        // Spring stops when a variable is missing, but not when it is set and empty: stop here too, at startup,
        // instead of running with an admin nobody meant to configure
        if (email == null || email.isBlank())
            throw new IllegalStateException("ADMIN_EMAIL must not be blank");
        if (password == null || password.length() < MINIMUM_PASSWORD_LENGTH)
            throw new IllegalStateException(
                    "ADMIN_PASSWORD must be at least " + MINIMUM_PASSWORD_LENGTH + " characters");

        this.email = normalize(email);
        this.passwordHash = passwordEncoder.encode(password);
    }

    public String passwordHash() {
        return passwordHash;
    }

    // Emails are compared the way customers' emails are stored: trimmed and lowercase
    public boolean hasEmail(String candidate) {
        return candidate != null && email.equals(normalize(candidate));
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
