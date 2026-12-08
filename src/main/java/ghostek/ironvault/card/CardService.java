package ghostek.ironvault.card;

import ghostek.ironvault.account.Account;
import ghostek.ironvault.account.AccountClosed;
import ghostek.ironvault.account.AccountService;
import ghostek.ironvault.account.AccountStatus;
import ghostek.ironvault.card.dto.CardLimits;
import ghostek.ironvault.card.dto.CardResponse;
import ghostek.ironvault.card.dto.CardV2Response;
import ghostek.ironvault.common.exception.BusinessRuleException;
import ghostek.ironvault.common.exception.InvalidPatchException;
import ghostek.ironvault.common.exception.ResourceNotFoundException;
import ghostek.ironvault.common.patch.JsonPatch;
import ghostek.ironvault.common.patch.JsonPatchOperation;
import ghostek.ironvault.customer.CustomerService;
import jakarta.validation.Validator;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

@Service
@RequiredArgsConstructor
public class CardService {

    // Same value as the column default in V5
    private static final BigDecimal DEFAULT_DAILY_LIMIT = new BigDecimal("1000.00");
    private static final int YEARS_VALID = 4;
    // The one path a JSON Patch may touch: the status has its own endpoint, the rest never changes
    private static final Set<String> LIMIT_PATHS = Set.of("/dailyLimit");

    // The access rules of the reads, written once and shared by both versions of each, so 2.0 can never be weaker
    private static final String OWNER_OF_CARD_OR_ADMIN = "hasRole('ADMIN') or @cardAccess.isOwner(#id, authentication)";
    private static final String OWNER_OF_ACCOUNT_OR_ADMIN =
            "hasRole('ADMIN') or @accountAccess.isOwner(#iban, authentication)";
    private static final String CUSTOMER_OR_ADMIN = "hasRole('ADMIN') or #customerId.toString() == authentication.name";

    private final CardRepository cardRepository;
    // Accounts are looked up through their service, which also normalizes the IBAN and answers 404
    private final AccountService accountService;
    // Another module is reached through its service: it answers 404 for an unknown customer
    private final CustomerService customerService;
    // Jackson's mapper turns the limits into a JSON tree for the patch and back; the validator checks the result
    private final JsonMapper jsonMapper;
    private final Validator validator;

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
    @PreAuthorize(OWNER_OF_CARD_OR_ADMIN)
    public VersionedCard<CardResponse> getById(Long id) {
        Card card = findCard(id);
        return new VersionedCard<>(CardResponse.from(card), card.getVersion());
    }

    // The same card in version 2.0, with the same version for its ETag. Built here, inside the transaction,
    // because it reads the currency of the LAZY account
    @Transactional(readOnly = true)
    @PreAuthorize(OWNER_OF_CARD_OR_ADMIN)
    public VersionedCard<CardV2Response> getByIdV2(Long id) {
        Card card = findCard(id);
        return new VersionedCard<>(CardV2Response.from(card), card.getVersion());
    }

    // An unknown account is a 404; an account without cards is an empty list, not an error
    @Transactional(readOnly = true)
    @PreAuthorize(OWNER_OF_ACCOUNT_OR_ADMIN)
    public List<CardResponse> listByAccount(String iban) {
        return cardsOfAccount(iban).stream().map(CardResponse::from).toList();
    }

    @Transactional(readOnly = true)
    @PreAuthorize(OWNER_OF_ACCOUNT_OR_ADMIN)
    public List<CardV2Response> listByAccountV2(String iban) {
        return cardsOfAccount(iban).stream().map(CardV2Response::from).toList();
    }

    // Every card of every account of the customer, in id order, cancelled ones and those of closed accounts too:
    // each carries its status and the IBAN of its account. The rule of the customer's account list: the customer
    // themselves or an admin. An unknown customer is 404, which only an admin reaches; no cards is []
    @Transactional(readOnly = true)
    @PreAuthorize(CUSTOMER_OR_ADMIN)
    public List<CardResponse> listByCustomer(Long customerId) {
        return cardsOfCustomer(customerId).stream().map(CardResponse::from).toList();
    }

    @Transactional(readOnly = true)
    @PreAuthorize(CUSTOMER_OR_ADMIN)
    public List<CardV2Response> listByCustomerV2(Long customerId) {
        return cardsOfCustomer(customerId).stream().map(CardV2Response::from).toList();
    }

    // The entities behind both versions of each list; each version maps them inside its own transaction
    private List<Card> cardsOfAccount(String iban) {
        Account account = accountService.getEntityByIban(iban);
        return cardRepository.findByAccountIdOrderByIdAsc(account.getId());
    }

    private List<Card> cardsOfCustomer(Long customerId) {
        customerService.getById(customerId);
        return cardRepository.findByAccountCustomerIdOrderByIdAsc(customerId);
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

    // For CardExpiryJob only. No @PreAuthorize: the job runs on the scheduler's thread with no logged-in user, and
    // no controller calls it. A card is valid until the last day of its expiry month, so one whose expiryDate is
    // today still works; from tomorrow it is cancelled, blocked or not. Today in UTC, the clock issue uses. The
    // cards are managed, so changing their status is enough. Returns how many were cancelled
    @Transactional
    public int cancelExpiredCards() {
        List<Card> expired = cardRepository.findByStatusNotAndExpiryDateBefore(CardStatus.CANCELLED,
                LocalDate.now(ZoneOffset.UTC));
        expired.forEach(card -> card.setStatus(CardStatus.CANCELLED));
        return expired.size();
    }

    // PATCH with a JSON Patch on the daily limit (course page 15), the way the standing orders do it: the paths are
    // checked before anything is applied, the patch runs on a JSON tree of CardLimits, the kind of the value is
    // checked on the JSON and the result is validated. The rule of changeStatus: the owner or an admin, and another
    // customer gets 403 even for an unknown id. A blocked card can change its limit; a cancelled one is final
    @Transactional
    @PreAuthorize("hasRole('ADMIN') or @cardAccess.isOwner(#id, authentication)")
    public void patch(Long id, List<JsonPatchOperation> operations) {
        Card card = findCard(id);
        if (card.getStatus() == CardStatus.CANCELLED) {
            throw new BusinessRuleException("Card " + id + " is cancelled and cannot change its limit");
        }
        refuseOtherPaths(operations);
        JsonNode current = jsonMapper.valueToTree(CardLimits.from(card));
        CardLimits patched = readLimits(JsonPatch.apply(operations, current));
        validate(patched);

        // No save(): the card is managed, so Hibernate writes the change when the transaction commits
        card.setDailyLimit(patched.dailyLimit().setScale(2));
    }

    // Checked before anything is applied, so the whole patch is refused (422). A missing operation or a path that is
    // not a JSON Pointer is left to JsonPatch, which answers 400 for it
    private static void refuseOtherPaths(List<JsonPatchOperation> operations) {
        Map<String, String> errors = new TreeMap<>();
        for (JsonPatchOperation operation : operations) {
            if (operation != null && operation.path() != null && operation.path().startsWith("/")
                    && !LIMIT_PATHS.contains(operation.path())) {
                errors.put(operation.path(), "Only /dailyLimit can be patched");
            }
        }
        if (!errors.isEmpty()) {
            throw new InvalidPatchException("The patch touches data that cannot be changed", errors);
        }
    }

    // The kind of the value is checked on the JSON first: Jackson would read "250.00" in quotes as a number by
    // itself. A null or removed limit is left to the validation (required)
    private CardLimits readLimits(JsonNode patched) {
        JsonNode dailyLimit = patched.get("dailyLimit");
        if (dailyLimit != null && !dailyLimit.isNull() && !dailyLimit.isNumber()) {
            throw new InvalidPatchException("The patch gives a field a value of the wrong type",
                    Map.of("dailyLimit", "Must be a number"));
        }
        return jsonMapper.treeToValue(patched, CardLimits.class);
    }

    // The rules of CardLimits on the patched data: a broken one refuses the patch with 422 and the same errors map
    // a 400 has
    private void validate(CardLimits limits) {
        Map<String, String> errors = new TreeMap<>();
        validator.validate(limits).forEach(violation -> errors.merge(
                violation.getPropertyPath().toString(), violation.getMessage(), (first, second) -> first + "; " + second));
        if (!errors.isEmpty()) {
            throw new InvalidPatchException("The patch would leave the card's limits invalid", errors);
        }
    }

    private Card findCard(Long id) {
        return cardRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Card " + id + " not found"));
    }
}
