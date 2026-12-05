package ghostek.ironvault.account;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface AccountRepository extends JpaRepository<Account, Long> {
    // Derived queries: Spring builds the SQL from the method name
    Optional<Account> findByIban(String iban);

    // exists...: a "is there a row" query, used by AccountAccess to check the owner without loading the account
    boolean existsByIbanAndCustomerId(String iban, Long customerId);

    // StatusNot: "where status <> ?", for the accounts of a customer that are not closed yet
    boolean existsByCustomerIdAndStatusNot(Long customerId, AccountStatus status);

    // CustomerId: Spring follows the customer relation and compares its id
    List<Account> findByCustomerIdOrderByIdAsc(Long customerId);

    // Native SQL because sequences are a PostgreSQL feature that JPQL cannot call
    @Query(value = "SELECT nextval('account_number_seq')", nativeQuery = true)
    long nextAccountNumber();
}
