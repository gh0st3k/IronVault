package ghostek.ironvault.statement;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface StatementRepository extends JpaRepository<Statement, Long> {

    // Spring follows account and then its customer: is this statement of one of the customer's accounts?
    boolean existsByIdAndAccountCustomerId(Long id, Long customerId);
}
