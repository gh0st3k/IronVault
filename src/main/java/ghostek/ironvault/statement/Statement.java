package ghostek.ironvault.statement;

import ghostek.ironvault.account.Account;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

// The summary of one account for one month. The figures are empty while the statement is PENDING
@Getter @Setter
@NoArgsConstructor
@Entity
@Table(name = "statements")
public class Statement {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // LAZY: the account is only loaded when someone reads it, such as the IBAN for the response
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id")
    private Account account;

    // Always the first day of the month: a DATE column, since SQL has no year-month type
    @Column(nullable = false)
    private LocalDate month;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private StatementStatus status;

    @Column(precision = 19, scale = 2)
    private BigDecimal openingBalance;

    @Column(precision = 19, scale = 2)
    private BigDecimal closingBalance;

    @Column(precision = 19, scale = 2)
    private BigDecimal totalIn;

    @Column(precision = 19, scale = 2)
    private BigDecimal totalOut;

    private Integer movementCount;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    private OffsetDateTime readyAt;
}
