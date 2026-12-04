package ghostek.ironvault.card;

import ghostek.ironvault.account.Account;
import ghostek.ironvault.account.AccountService;
import ghostek.ironvault.account.AccountStatus;
import ghostek.ironvault.card.dto.CardResponse;
import ghostek.ironvault.common.exception.BusinessRuleException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.ZoneOffset;

@Service
@RequiredArgsConstructor
public class CardService {

    // Same value as the column default in V5
    private static final BigDecimal DEFAULT_DAILY_LIMIT = new BigDecimal("1000.00");
    private static final int YEARS_VALID = 4;

    private final CardRepository cardRepository;
    // Accounts are looked up through their service, which also normalizes the IBAN and answers 404
    private final AccountService accountService;

    // The account lookup and the insert run in one transaction, so the account cannot change in between
    @Transactional
    public CardResponse issue(String iban) {
        Account account = accountService.getEntityByIban(iban);
        // A frozen or closed account is understood but breaks a rule: 409, not 400
        if (account.getStatus() != AccountStatus.ACTIVE) {
            throw new BusinessRuleException("Account " + account.getIban() + " is not active and cannot get cards");
        }

        // A billion random numbers make a clash rare, but the column is unique, so we draw again if it happens
        String number;
        do {
            number = CardNumbers.generate();
        } while (cardRepository.existsByNumber(number));

        Card card = new Card();
        card.setAccount(account);
        card.setNumber(number);
        // Valid until the last day of the month, four years from now
        card.setExpiryDate(YearMonth.now(ZoneOffset.UTC).plusYears(YEARS_VALID).atEndOfMonth());
        card.setType(CardType.DEBIT);
        card.setStatus(CardStatus.ACTIVE);
        card.setDailyLimit(DEFAULT_DAILY_LIMIT);
        // createdAt is set by @CreationTimestamp

        return CardResponse.from(cardRepository.save(card));
    }
}
