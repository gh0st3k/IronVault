package ghostek.ironvault.account;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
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

    // SELECT ... FOR UPDATE: PostgreSQL locks the row until the transaction ends. Closing reads the account
    // with it first, so a card issued at the same moment waits and then sees the account already CLOSED
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Account a where a.iban = :iban")
    Optional<Account> findByIbanForUpdate(String iban);

    // SELECT ... FOR SHARE: other readers go on, but a FOR UPDATE (a close) waits for it until the transaction
    // ends. Issuing a card reads the account with it, so a close at the same moment cancels the new card too
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select a from Account a where a.iban = :iban")
    Optional<Account> findByIbanForShare(String iban);

    // Native SQL because sequences are a PostgreSQL feature that JPQL cannot call
    @Query(value = "SELECT nextval('account_number_seq')", nativeQuery = true)
    long nextAccountNumber();
}
