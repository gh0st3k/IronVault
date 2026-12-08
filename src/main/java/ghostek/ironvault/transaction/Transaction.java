package ghostek.ironvault.transaction;

import ghostek.ironvault.account.Account;
import ghostek.ironvault.account.AccountCurrency;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

// One movement of money on one account. Rows are only inserted, never changed, so the ledger is the history
@Getter @Setter
@NoArgsConstructor
@Entity
@Table(name = "transactions")
public class Transaction {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // LAZY: listing movements does not load the account of each one unless someone reads it
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id")
    private Account account;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private TransactionType type;

    // Always positive: the type says the direction
    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal balanceAfter;

    // Copied from the account at the time of the movement, so the row reads on its own
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 3)
    private AccountCurrency currency;

    // The other side of a transfer; empty for deposits and withdrawals
    @Column(length = 34)
    private String counterpartyIban;

    private String description;

    // The same id on both movements of one transfer
    private Long transferId;

    // The client's Idempotency-Key of a deposit or a withdrawal, unique per account; empty when it sent none
    private UUID idempotencyKey;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private OffsetDateTime createdAt;
}
