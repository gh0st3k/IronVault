package ghostek.ironvault.customer.dto;

import ghostek.ironvault.customer.Customer;

public record CustomerResponse(Long id, String firstName) {
    public static CustomerResponse from(Customer customer) {
        return new CustomerResponse(customer.getId(), customer.getFirstName());
    }
}
