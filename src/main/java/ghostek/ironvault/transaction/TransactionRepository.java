package ghostek.ironvault.transaction;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface TransactionRepository extends JpaRepository<Transaction, Long> {

    // Derived query: the movement a previous request with this Idempotency-Key made on this account, if any.
    // AccountIban walks transaction.account.iban, one join
    Optional<Transaction> findByAccountIbanAndIdempotencyKey(String iban, UUID idempotencyKey);

    // Spring follows account and then its customer: is this movement on one of the customer's accounts?
    boolean existsByIdAndAccountCustomerId(Long id, Long customerId);

    // The cursor feed: the newest movements of an account, and then the ones older than the cursor. Limit is
    // Spring Data's way to cap a derived query; ids grow with time and never tie, so they work as the cursor.
    // The paged history needs no method here: JpaRepository already has findAll(Example, Pageable)
    List<Transaction> findByAccountIdOrderByIdDesc(Long accountId, Limit limit);

    List<Transaction> findByAccountIdAndIdLessThanOrderByIdDesc(Long accountId, Long id, Limit limit);

    // The movements of an account inside a month, oldest first, for its statement. Between includes both ends
    List<Transaction> findByAccountIdAndCreatedAtBetweenOrderByIdAsc(Long accountId, OffsetDateTime from,
                                                                    OffsetDateTime to);

    // The last movement before a moment: its balanceAfter is the balance a statement opens with
    Optional<Transaction> findFirstByAccountIdAndCreatedAtBeforeOrderByIdDesc(Long accountId, OffsetDateTime moment);

    // For the ledger check: the newest movement of every account (the highest id of its account, the subquery)
    // whose balanceAfter is not the balance of its account. join fetch loads the account in the same query. One
    // statement on purpose: it sees one snapshot of the database, so a transfer that commits meanwhile is in it
    // whole or not at all. An account without movements has no row here, so it is never looked at
    @Query("""
            select t from Transaction t join fetch t.account a
            where t.id = (select max(t2.id) from Transaction t2 where t2.account = a)
              and t.balanceAfter <> a.balance
            order by a.id
            """)
    List<Transaction> findNewestThatDoNotMatchTheirAccount();
}
