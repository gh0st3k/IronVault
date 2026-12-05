package ghostek.ironvault.card;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface CardRepository extends JpaRepository<Card, Long> {
    // Derived queries: Spring builds the SQL from the method name.
    // exists... runs a cheap "is there a row" query instead of loading the card
    boolean existsByNumber(String number);

    // AccountCustomerId: Spring follows card.account.customer.id, one join in the query. Used by CardAccess
    boolean existsByIdAndAccountCustomerId(Long id, Long customerId);

    // AccountId: Spring follows the account relation and compares its id
    List<Card> findByAccountIdOrderByIdAsc(Long accountId);
}
