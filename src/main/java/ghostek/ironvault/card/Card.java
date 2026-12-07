package ghostek.ironvault.card;

import ghostek.ironvault.account.Account;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

@Getter @Setter
@NoArgsConstructor
@Entity
@Table(name = "cards")
public class Card {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // LAZY: the account is only loaded if someone reads it. optional = false: every card has an account
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id")
    private Account account;

    // A real bank would encrypt the full number (PCI DSS). We store it in clear but never return it:
    // responses only carry the masked form
    @Column(nullable = false, unique = true, length = 16)
    private String number;

    // A card is valid until the last day of its expiry month
    @Column(nullable = false)
    private LocalDate expiryDate;

    // STRING stores the name, not the position: reordering the enum cannot corrupt data
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private CardType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CardStatus status;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal dailyLimit;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    // Optimistic locking, as on Account: Hibernate adds 1 on every change and "WHERE version = ?" to the update,
    // so of two changes at the same moment the second fails (409) instead of overwriting the first. It is also
    // the ETag of GET /api/cards/{id}
    @Version
    @Column(nullable = false)
    private Long version;
}
