package ghostek.ironvault.customer.dto;

import ghostek.ironvault.customer.DocumentType;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record CustomerRequest(
        @NotNull(message = "Document type is required")
        DocumentType documentType,

        @NotBlank(message = "Document country is required")
        @Pattern(regexp = "[A-Za-z]{2}", message = "Document country must be a 2-letter country code")
        String documentCountry,

        @NotBlank(message = "Document number is required")
        @Size(max = 20, message = "Document number must be at most 20 characters")
        String documentNumber,

        @NotBlank(message = "Password is required")
        @Size(min = 8, max = 128, message = "Password must be between 8 and 128 characters")
        String password,

        @NotBlank(message = "Password confirmation is required")
        String confirmPassword,

        @NotBlank(message = "First name is required")
        @Size(max = 100, message = "First name must be at most 100 characters")
        String firstName,

        @NotBlank(message = "First surname is required")
        @Size(max = 100, message = "First surname must be at most 100 characters")
        String firstSurname,

        @Size(max = 100, message = "Second surname must be at most 100 characters")
        String secondSurname,

        @NotBlank(message = "Email is required")
        @Email(message = "Please provide a valid email address")
        @Size(max = 320, message = "Email must be at most 320 characters")
        String email,

        @NotBlank(message = "Phone number is required")
        @Size(max = 50, message = "Phone number must be at most 50 characters")
        String phone,

        @NotBlank(message = "Address is required")
        @Size(max = 100, message = "Address must be at most 100 characters")
        String address,

        @NotNull(message = "Birth date is required")
        @Past(message = "Birth date must be in the past")
        LocalDate birthDate
) {
}