package ghostek.ironvault.customer.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import ghostek.ironvault.customer.DocumentType;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

@Schema(description = "Data to register a customer")
public record CustomerRequest(
        @NotNull(message = "Document type is required")
        @Schema(description = "Kind of identity document", example = "DNI")
        DocumentType documentType,

        @NotBlank(message = "Document country is required")
        @Pattern(regexp = "[A-Za-z]{2}", message = "Document country must be a 2-letter country code")
        @Schema(description = "Two-letter country that issued the document", example = "ES")
        String documentCountry,

        @NotBlank(message = "Document number is required")
        @Size(max = 20, message = "Document number must be at most 20 characters")
        @Schema(description = "Number of the document", example = "12345678Z")
        String documentNumber,

        @NotBlank(message = "Password is required")
        @Size(min = 8, max = 128, message = "Password must be between 8 and 128 characters")
        @Schema(description = "Password, 8 to 128 characters", example = "correct-horse-battery")
        String password,

        @NotBlank(message = "Password confirmation is required")
        @Schema(description = "Same password again", example = "correct-horse-battery")
        String confirmPassword,

        @NotBlank(message = "First name is required")
        @Size(max = 100, message = "First name must be at most 100 characters")
        @Schema(description = "First name", example = "Ana")
        String firstName,

        @NotBlank(message = "First surname is required")
        @Size(max = 100, message = "First surname must be at most 100 characters")
        @Schema(description = "First surname", example = "García")
        String firstSurname,

        @Size(max = 100, message = "Second surname must be at most 100 characters")
        @Schema(description = "Second surname, optional", example = "López")
        String secondSurname,

        @NotBlank(message = "Email is required")
        @Email(message = "Please provide a valid email address")
        @Size(max = 320, message = "Email must be at most 320 characters")
        @Schema(description = "Email, also the login", example = "ana@example.com")
        String email,

        @NotBlank(message = "Phone number is required")
        @Size(max = 50, message = "Phone number must be at most 50 characters")
        @Schema(description = "Phone number", example = "600123456")
        String phone,

        @NotBlank(message = "Address is required")
        @Size(max = 100, message = "Address must be at most 100 characters")
        @Schema(description = "Postal address", example = "Rúa do Franco 1, Santiago")
        String address,

        @NotNull(message = "Birth date is required")
        @Past(message = "Birth date must be in the past")
        @Schema(description = "Date of birth, the customer must be over 18", example = "1990-04-12")
        LocalDate birthDate
) {
}