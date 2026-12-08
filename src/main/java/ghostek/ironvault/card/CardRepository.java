package ghostek.ironvault.card;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Example;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface CardRepository extends JpaRepository<Card, Long> {
    // PESSIMISTIC_WRITE: on PostgreSQL Hibernate 7 sends SELECT ... FOR NO KEY UPDATE, which holds the row until
    // the transaction ends. A payment reads its card with it (#425), so a second payment of the same card waits for
    // the first to commit and then counts it against the daily limit
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Card c where c.id = :id")
    Optional<Card> findByIdForUpdate(Long id);

    // Derived queries: Spring builds the SQL from the method name.
    // exists... runs a cheap "is there a row" query instead of loading the card
    boolean existsByNumber(String number);

    // AccountCustomerId: Spring follows card.account.customer.id, one join in the query. Used by CardAccess
    boolean existsByIdAndAccountCustomerId(Long id, Long customerId);

    // AccountId: Spring follows the account relation and compares its id
    List<Card> findByAccountIdOrderByIdAsc(Long accountId);

    // AccountCustomerId: Spring follows card.account.customer.id, one join, for every card of a customer.
    // @EntityGraph loads each card's account in the same query, because the response reads its IBAN: without it
    // every card would cost one more query (N+1, course page 11)
    @EntityGraph(attributePaths = "account")
    List<Card> findByAccountCustomerIdOrderByIdAsc(Long customerId);

    // StatusNot and ExpiryDateBefore: "where status <> ? and expiry_date < ?". The cards still in use whose last
    // valid day is over, for the nightly expiry job
    List<Card> findByStatusNotAndExpiryDateBefore(CardStatus status, LocalDate date);

    // The Query by Example search JpaRepository already has, declared again only to add @EntityGraph: the response
    // reads the IBAN of each card's LAZY account, which would cost one more query per card (N+1, course page 11).
    // With it the account comes in the same query as the page
    @Override
    @EntityGraph(attributePaths = "account")
    <S extends Card> Page<S> findAll(Example<S> example, Pageable pageable);
}
