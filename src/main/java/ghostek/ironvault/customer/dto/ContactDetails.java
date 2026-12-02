package ghostek.ironvault.customer.dto;

import ghostek.ironvault.customer.Customer;

// The part of a customer that PATCH /api/customers/{id} may change. The JSON Patch is applied to this
// view, never to the entity, so a patch cannot reach the name, the document or the password hash
public record ContactDetails(String email, String phone, String address) {

    public static ContactDetails from(Customer customer) {
        return new ContactDetails(customer.getEmail(), customer.getPhone(), customer.getAddress());
    }
}
