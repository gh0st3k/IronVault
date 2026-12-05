package ghostek.ironvault.transaction;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface TransactionRepository extends JpaRepository<Transaction, Long> {

    // Spring follows account and then its customer: is this movement on one of the customer's accounts?
    boolean existsByIdAndAccountCustomerId(Long id, Long customerId);

    // The cursor feed: the newest movements of an account, and then the ones older than the cursor. Limit is
    // Spring Data's way to cap a derived query; ids grow with time and never tie, so they work as the cursor.
    // The paged history needs no method here: JpaRepository already has findAll(Example, Pageable)
    List<Transaction> findByAccountIdOrderByIdDesc(Long accountId, Limit limit);

    List<Transaction> findByAccountIdAndIdLessThanOrderByIdDesc(Long accountId, Long id, Limit limit);
}
