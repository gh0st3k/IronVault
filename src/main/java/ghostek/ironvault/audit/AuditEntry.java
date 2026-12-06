package ghostek.ironvault.audit;

import ghostek.ironvault.account.AccountCurrency;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

// One line of the audit log: a copy of what the TransferCompleted event said. The transfer is kept as a plain
// id, not a @ManyToOne, so the audit module never loads entities of the transaction module
@Getter @Setter
@NoArgsConstructor
@Entity
@Table(name = "audit_log")
public class AuditEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, updatable = false)
    private Long transferId;

    @Column(nullable = false, length = 24, updatable = false)
    private String fromIban;

    @Column(nullable = false, length = 24, updatable = false)
    private String toIban;

    @Column(nullable = false, precision = 19, scale = 2, updatable = false)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 3, updatable = false)
    private AccountCurrency currency;

    // When the transfer happened, from the event
    @Column(nullable = false, updatable = false)
    private OffsetDateTime completedAt;

    // When this line was written, a moment after the commit
    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private OffsetDateTime recordedAt;
}
