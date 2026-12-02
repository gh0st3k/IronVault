package ghostek.ironvault.account;

import ghostek.ironvault.customer.Customer;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Getter @Setter
@NoArgsConstructor
@Entity
@Table(name = "accounts")
public class Account {
    // The IBAN is the natural key used in URLs, but the primary key stays a plain number
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 24)
    private String iban;

    // LAZY: the customer is only loaded from the database if someone reads it.
    // optional = false: every account has an owner, so Hibernate can use an inner join
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_id")
    private Customer customer;

    // STRING stores the name ("CHECKING"), not the position: reordering the enum cannot corrupt data
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AccountType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 3)
    private AccountCurrency currency;

    // BigDecimal, never double: 0.1 + 0.2 must be exactly 0.3 with money
    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal balance;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AccountStatus status;

    // Optimistic locking for concurrent transfers: Hibernate adds "WHERE version = ?" to every update,
    // so if two transactions change the same account, the second one fails instead of overwriting it
    @Version
    @Column(nullable = false)
    private Long version;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    private OffsetDateTime closedAt;
}
