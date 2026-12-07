package ghostek.ironvault.card;

import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface CardPaymentRepository extends JpaRepository<CardPayment, Long> {

    // What a card has paid since a moment, for its daily limit. sum of no rows is null in SQL, so coalesce turns
    // it into 0 for the first payment of the day
    @Query("""
            select coalesce(sum(p.amount), 0) from CardPayment p
            where p.card.id = :cardId and p.createdAt >= :since
            """)
    BigDecimal sumPaidSince(Long cardId, OffsetDateTime since);

    // The payments of one card, in the page and order the service asks for
    Page<CardPayment> findByCardId(Long cardId, Pageable pageable);

    // The cursor feed: the newest payments of a card, and then the ones older than the cursor. Limit caps a
    // derived query; ids grow with every payment and never tie, so they work as the cursor
    List<CardPayment> findByCardIdOrderByIdDesc(Long cardId, Limit limit);

    List<CardPayment> findByCardIdAndIdLessThanOrderByIdDesc(Long cardId, Long id, Limit limit);

    // A payment through the URL of its card: one of another card is not found
    Optional<CardPayment> findByIdAndCardId(Long id, Long cardId);
}
