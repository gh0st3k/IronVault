package ghostek.ironvault.customer.dto;

import ghostek.ironvault.customer.Customer;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;

// closedAt is null while the customer is active, so a client can tell a closed customer apart
@Schema(description = "Public fields of a customer")
public record CustomerResponse(
        @Schema(description = "Id of the customer", example = "7")
        Long id,
        @Schema(description = "First name", example = "Ana")
        String firstName,
        @Schema(description = "When the customer was closed, null while active", example = "2026-12-01T10:15:30Z")
        OffsetDateTime closedAt) {
    public static CustomerResponse from(Customer customer) {
        return new CustomerResponse(customer.getId(), customer.getFirstName(), customer.getClosedAt());
    }
}
