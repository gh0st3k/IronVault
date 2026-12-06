package ghostek.ironvault.standingorder;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface StandingOrderRepository extends JpaRepository<StandingOrder, Long> {

    // The active orders of an account, oldest first. CancelledAtIsNull becomes "cancelled_at IS NULL"
    List<StandingOrder> findByAccountIdAndCancelledAtIsNullOrderByIdAsc(Long accountId);

    // Spring follows order -> account -> customer: does the order take money from one of the customer's accounts?
    boolean existsByIdAndAccountCustomerId(Long id, Long customerId);

    // The active orders whose day has come. @EntityGraph loads each account in the same query (course page 11),
    // so reading their IBANs and owners does not run one more query per order
    @EntityGraph(attributePaths = "account")
    List<StandingOrder> findByCancelledAtIsNullAndNextRunOnLessThanEqualOrderByIdAsc(LocalDate day);
}
