package ghostek.ironvault.card;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

// One payment made with a card. The money left the account as a CARD_PAYMENT movement; this row says which card
// paid it and where
@Getter @Setter
@NoArgsConstructor
@Entity
@Table(name = "card_payments")
public class CardPayment {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // LAZY: the card is only loaded if someone reads it. optional = false: every payment has a card
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "card_id")
    private Card card;

    // A plain id and not a relation: the movement belongs to the transaction module, which we only reach
    // through its service
    @Column(nullable = false, unique = true)
    private Long transactionId;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, length = 100)
    private String merchant;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private OffsetDateTime createdAt;
}
