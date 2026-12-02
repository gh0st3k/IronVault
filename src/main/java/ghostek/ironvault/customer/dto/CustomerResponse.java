package ghostek.ironvault.customer.dto;

import ghostek.ironvault.customer.Customer;

import java.time.OffsetDateTime;

// closedAt is null while the customer is active, so a client can tell a closed customer apart
public record CustomerResponse(Long id, String firstName, OffsetDateTime closedAt) {
    public static CustomerResponse from(Customer customer) {
        return new CustomerResponse(customer.getId(), customer.getFirstName(), customer.getClosedAt());
    }
}
