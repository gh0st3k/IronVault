package ghostek.ironvault.transaction;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface TransactionRepository extends JpaRepository<Transaction, Long> {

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
}
