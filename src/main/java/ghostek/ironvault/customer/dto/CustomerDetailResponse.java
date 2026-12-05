package ghostek.ironvault.customer.dto;

import ghostek.ironvault.customer.Customer;
import ghostek.ironvault.customer.DocumentType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.time.OffsetDateTime;

// The whole record of one customer, for GET /api/customers/{id}: only the customer themselves or an admin
// reach it, and the profile page shows and edits it. Registration and the admin list keep the short
// CustomerResponse. Never the password hash
@Schema(description = "One customer's record, without the password")
public record CustomerDetailResponse(
        @Schema(description = "Id of the customer", example = "7")
        Long id,
        @Schema(description = "Type of identity document", example = "DNI")
        DocumentType documentType,
        @Schema(description = "Country that issued the document, two letters", example = "ES")
        String documentCountry,
        @Schema(description = "Document number", example = "12345678Z")
        String documentNumber,
        @Schema(description = "First name", example = "Ana")
        String firstName,
        @Schema(description = "First surname", example = "García")
        String firstSurname,
        @Schema(description = "Second surname, null when there is none", example = "López")
        String secondSurname,
        @Schema(description = "Birth date", example = "1990-05-17")
        LocalDate birthDate,
        @Schema(description = "Email, also used to log in", example = "ana@example.com")
        String email,
        @Schema(description = "Phone number", example = "600000000")
        String phone,
        @Schema(description = "Postal address", example = "Rúa do Vilar 1, Santiago")
        String address,
        @Schema(description = "When the customer was closed, null while active", example = "2026-12-01T10:15:30Z")
        OffsetDateTime closedAt
) {
    public static CustomerDetailResponse from(Customer customer) {
        return new CustomerDetailResponse(customer.getId(), customer.getDocumentType(),
                customer.getDocumentCountry(), customer.getDocumentNumber(), customer.getFirstName(),
                customer.getFirstSurname(), customer.getSecondSurname(), customer.getBirthDate(),
                customer.getEmail(), customer.getPhone(), customer.getAddress(), customer.getClosedAt());
    }
}
