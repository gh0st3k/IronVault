package ghostek.ironvault.transaction;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface TransactionRepository extends JpaRepository<Transaction, Long> {

    // Spring follows account and then its customer: is this movement on one of the customer's accounts?
    boolean existsByIdAndAccountCustomerId(Long id, Long customerId);
}
