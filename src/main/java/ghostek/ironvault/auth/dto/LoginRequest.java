package ghostek.ironvault.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// No @Email: a badly written email is simply a failed login (401), like any other unknown email
public record LoginRequest(
        @NotBlank(message = "Email is required")
        String email,

        // The same limit as at registration, so nobody makes the server hash a huge text
        @NotBlank(message = "Password is required")
        @Size(max = 128, message = "Password must be at most 128 characters")
        String password
) {

    // A record prints every field in toString: keep the password out of any log line
    @Override
    public String toString() {
        return "LoginRequest[email=" + email + ", password=***]";
    }
}
