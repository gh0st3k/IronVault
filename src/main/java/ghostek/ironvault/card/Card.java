package ghostek.ironvault.card;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.ZonedDateTime;
import java.util.UUID;

@Getter @Setter
@NoArgsConstructor
@Entity
public class Card {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String lastFourCard;

    @Column(nullable = false)
    private int token;

    @Column(nullable = false)
    private ZonedDateTime expirationDate;

    @Column(nullable = false)
    private CardStatus status;

    @Column(nullable = false)
    private CardType type;

    @Column(nullable = false)
    private ZonedDateTime createdAt;
}