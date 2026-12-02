package ghostek.ironvault.customer.dto;

import ghostek.ironvault.customer.Customer;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// The part of a customer that PATCH /api/customers/{id} may change. The JSON Patch is applied to this
// view, never to the entity, so a patch cannot reach the name, the document or the password hash.
// Same rules and messages as in CustomerRequest, checked on the result of the patch
public record ContactDetails(
        @NotBlank(message = "Email is required")
        @Email(message = "Please provide a valid email address")
        @Size(max = 320, message = "Email must be at most 320 characters")
        String email,

        @NotBlank(message = "Phone number is required")
        @Size(max = 50, message = "Phone number must be at most 50 characters")
        String phone,

        @NotBlank(message = "Address is required")
        @Size(max = 100, message = "Address must be at most 100 characters")
        String address
) {

    public static ContactDetails from(Customer customer) {
        return new ContactDetails(customer.getEmail(), customer.getPhone(), customer.getAddress());
    }
}
