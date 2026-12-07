package ghostek.ironvault.standingorder;

import ghostek.ironvault.account.Account;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

@Getter @Setter
@NoArgsConstructor
@Entity
@Table(name = "standing_orders")
public class StandingOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // The account the money leaves. LAZY: loaded only when someone reads it
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id")
    private Account account;

    // The destination is a plain IBAN, maybe of another bank's customer of ours: it is checked on every payment
    @Column(nullable = false, length = 24)
    private String toIban;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(length = 255)
    private String description;

    // The column is SMALLINT; @JdbcTypeCode tells Hibernate so, otherwise validate expects INTEGER for an Integer
    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(nullable = false)
    private Integer dayOfMonth;

    // Dates without a time: the job pays every order whose day has come, whatever the hour
    @Column(nullable = false)
    private LocalDate nextRunOn;

    private LocalDate lastRunOn;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private RunStatus lastStatus;

    private OffsetDateTime cancelledAt;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    public boolean isCancelled() {
        return cancelledAt != null;
    }
}
