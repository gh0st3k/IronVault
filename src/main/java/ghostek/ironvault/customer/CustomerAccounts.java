package ghostek.ironvault.customer;

// What the customer module needs to know about a customer's accounts, without reading the accounts table.
// The account module implements it, so the dependency still goes from account to customer, never back
public interface CustomerAccounts {

    // Any account that is not CLOSED: a frozen account still holds the customer's money
    boolean hasOpenAccounts(Long customerId);
}
