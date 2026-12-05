package ghostek.ironvault.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// No @Email: a badly written email is simply a failed login (401), like any other unknown email
@Schema(description = "Credentials of a customer")
public record LoginRequest(
        // The same limits as at registration: a huge email never reaches the database query, and nobody makes
        // the server hash a huge password
        @NotBlank(message = "Email is required")
        @Size(max = 320, message = "Email must be at most 320 characters")
        @Schema(description = "Email used at registration", example = "ana@ironvault.example")
        String email,

        @NotBlank(message = "Password is required")
        @Size(max = 128, message = "Password must be at most 128 characters")
        @Schema(description = "Password", example = "IronVault-Demo-26")
        String password
) {

    // A record prints every field in toString: keep the password out of any log line
    @Override
    public String toString() {
        return "LoginRequest[email=" + email + ", password=***]";
    }
}
