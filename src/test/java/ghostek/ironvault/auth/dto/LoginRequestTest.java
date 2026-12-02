package ghostek.ironvault.auth.dto;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LoginRequestTest {

    // A request that ends up in a log line must not carry the password with it
    @Test
    void toString_hidesThePassword() {
        assertEquals("LoginRequest[email=ana@example.com, password=***]",
                new LoginRequest("ana@example.com", "CorrectHorse42!").toString());
    }
}
