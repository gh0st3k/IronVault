package ghostek.ironvault.card;

import ghostek.ironvault.account.Account;
import ghostek.ironvault.account.AccountClosed;
import ghostek.ironvault.account.AccountService;
import ghostek.ironvault.account.AccountStatus;
import ghostek.ironvault.card.dto.CardResponse;
import ghostek.ironvault.common.exception.BusinessRuleException;
import ghostek.ironvault.common.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Example;
import org.springframework.data.domain.ExampleMatcher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;

@Service
@RequiredArgsConstructor
public class CardService {

    // Same value as the column default in V5
    private static final BigDecimal DEFAULT_DAILY_LIMIT = new BigDecimal("1000.00");
    private static final int YEARS_VALID = 4;

    private final CardRepository cardRepository;
    // Accounts are looked up through their service, which also normalizes the IBAN and answers 404
    private final AccountService accountService;

    // The account lookup and the insert run in one transaction, so the account cannot change in between.
    // Only the account's owner or an admin: @accountAccess is the AccountAccess bean, called from the rule
    // (a bean reference of Spring's expression language). Anyone else gets 403, even for an unknown IBAN
    @Transactional
    @PreAuthorize("hasRole('ADMIN') or @accountAccess.isOwner(#iban, authentication)")
    public CardResponse issue(String iban) {
        // FOR SHARE, so a close of this account cannot slip in between this check and the insert (#153)
        Account account = accountService.getEntityByIbanForShare(iban);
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

    // readOnly: no dirty checking, Hibernate does not keep copies of the loaded entities to compare on exit
    // Only the card's owner or an admin: @cardAccess follows card -> account -> customer
    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('ADMIN') or @cardAccess.isOwner(#id, authentication)")
    public CardResponse getById(Long id) {
        return CardResponse.from(findCard(id));
    }

    // An unknown account is a 404; an account without cards is an empty list, not an error
    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('ADMIN') or @accountAccess.isOwner(#iban, authentication)")
    public List<CardResponse> listByAccount(String iban) {
        Account account = accountService.getEntityByIban(iban);
        return cardRepository.findByAccountIdOrderByIdAsc(account.getId()).stream()
                .map(CardResponse::from)
                .toList();
    }

    // ACTIVE and BLOCKED go back and forth, and both can be cancelled. CANCELLED is final.
    // The same status again changes nothing and answers 200, so repeating the PUT is safe
    @Transactional
    @PreAuthorize("hasRole('ADMIN') or @cardAccess.isOwner(#id, authentication)")
    public CardResponse changeStatus(Long id, CardStatus newStatus) {
        Card card = findCard(id);
        if (card.getStatus() == newStatus) {
            return CardResponse.from(card);
        }
        if (card.getStatus() == CardStatus.CANCELLED) {
            throw new BusinessRuleException("Card " + id + " is cancelled and cannot change its status");
        }

        // No save(): the card is managed, so Hibernate writes the change when the transaction commits
        card.setStatus(newStatus);
        return CardResponse.from(card);
    }

    // Every card of the bank for an administrator, with optional filters (Query by Example, course page 12): a probe
    // card holds the given status and type, and withIgnoreNullValues leaves the null ones out of the query, so no
    // filter means every card. Card has no primitive field and no default value, so a new one is an empty probe.
    // Always by id, whatever sort the client sends, as the customer list
    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('ADMIN')")
    public Page<CardResponse> search(CardStatus status, CardType type, Pageable pageable) {
        Card probe = new Card();
        probe.setStatus(status);
        probe.setType(type);
        ExampleMatcher matcher = ExampleMatcher.matching().withIgnoreNullValues();
        Pageable byId = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by("id"));
        return cardRepository.findAll(Example.of(probe, matcher), byId).map(CardResponse::from);
    }

    // @EventListener: Spring calls this when an AccountClosed is published. It is synchronous, so it runs
    // inside the transaction that closes the account (course page 24): both commit or neither does.
    // The cards are managed entities of that transaction, so changing their status is enough
    @EventListener
    public void cancelCardsOfClosedAccount(AccountClosed event) {
        cardRepository.findByAccountIdOrderByIdAsc(event.accountId())
                .forEach(card -> card.setStatus(CardStatus.CANCELLED));
    }

    private Card findCard(Long id) {
        return cardRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Card " + id + " not found"));
    }
}
