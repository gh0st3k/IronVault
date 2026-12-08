package ghostek.ironvault.transaction;

import ghostek.ironvault.account.Account;
import ghostek.ironvault.account.AccountService;
import ghostek.ironvault.account.AccountStatus;
import ghostek.ironvault.account.Iban;
import ghostek.ironvault.common.exception.BusinessRuleException;
import ghostek.ironvault.common.exception.ResourceNotFoundException;
import ghostek.ironvault.transaction.dto.MovementRequest;
import ghostek.ironvault.transaction.dto.TransactionFeed;
import ghostek.ironvault.transaction.dto.TransactionResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Example;
import org.springframework.data.domain.ExampleMatcher;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// Every movement of money changes a balance and writes its ledger row in the same transaction (course page
// 23): both happen or neither does. Two movements on one account at the same time are caught by @Version on
// Account: the second commit fails and the client gets 409, never a lost update
@Service
@RequiredArgsConstructor
public class TransactionService {

    private final TransactionRepository transactionRepository;
    // Accounts belong to another module: we ask its service for the entity, never its repository
    private final AccountService accountService;

    // Money moves only by its owner's hand (#55): an admin can read every account but not empty one.
    // idempotencyKey may be null: the client sent none, and the deposit is made every time it is asked
    @Transactional
    @PreAuthorize("@accountAccess.isOwner(#iban, authentication)")
    public TransactionResponse deposit(String iban, UUID idempotencyKey, MovementRequest request) {
        Optional<TransactionResponse> previous = previous(iban, idempotencyKey, TransactionType.DEPOSIT, request);
        if (previous.isPresent()) {
            return previous.get();
        }
        Account account = accountService.getEntityByIban(iban);
        requireActive(account);
        requireRoomFor(account, amountOf(request));

        // No save(): the account is managed, so Hibernate writes the new balance when the transaction commits
        account.setBalance(account.getBalance().add(amountOf(request)));
        return TransactionResponse.from(record(account, TransactionType.DEPOSIT, request, idempotencyKey));
    }

    // The balance never goes below zero: the service refuses first with a 422 that says how much there is, and
    // the CHECK (balance >= 0) on the accounts table is the second guard behind it
    @Transactional
    @PreAuthorize("@accountAccess.isOwner(#iban, authentication)")
    public TransactionResponse withdraw(String iban, UUID idempotencyKey, MovementRequest request) {
        Optional<TransactionResponse> previous = previous(iban, idempotencyKey, TransactionType.WITHDRAWAL, request);
        return previous.orElseGet(() -> debit(iban, request, TransactionType.WITHDRAWAL, idempotencyKey));
    }

    // For the loser of a race between two requests with the same key: its insert hit the UNIQUE account and key
    // once the winner committed, so the winner's movement is there now. Its own transaction, since the loser's
    // one is already rolled back. Empty when no movement has the key, so the caller keeps the original error
    @Transactional(readOnly = true)
    @PreAuthorize("@accountAccess.isOwner(#iban, authentication)")
    public Optional<TransactionResponse> replayAfterRace(String iban, UUID idempotencyKey, TransactionType type,
                                                         MovementRequest request) {
        return previous(iban, idempotencyKey, type, request);
    }

    // A card payment takes the money as a withdrawal does, and the history shows it as CARD_PAYMENT. Called by the
    // card module, which checks the card and its daily limit first; the same rule, the owner only
    @Transactional
    @PreAuthorize("@accountAccess.isOwner(#iban, authentication)")
    public TransactionResponse payWithCard(String iban, MovementRequest request) {
        return debit(iban, request, TransactionType.CARD_PAYMENT, null);
    }

    // Same rule as reading the account: the owner or an admin. Anyone else gets 403 before the lookup, even for
    // an id that does not exist
    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('ADMIN') or @transactionAccess.isOwner(#id, authentication)")
    public TransactionResponse getById(Long id) {
        return transactionRepository.findById(id)
                .map(TransactionResponse::from)
                .orElseThrow(() -> new ResourceNotFoundException("Transaction " + id + " not found"));
    }

    // Page-based history with Query by Example (course page 12): a probe movement holds the filters, and null
    // fields are left out of the query. The probe's account carries only its id, so only the id is compared.
    // Owner or admin, like reading the account
    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('ADMIN') or @accountAccess.isOwner(#iban, authentication)")
    public Page<TransactionResponse> history(String iban, TransactionType type, String description,
                                             Pageable pageable) {
        Account account = accountService.getEntityByIban(iban);
        Account accountProbe = new Account();
        accountProbe.setId(account.getId());

        Transaction probe = new Transaction();
        probe.setAccount(accountProbe);
        probe.setType(type);
        probe.setDescription(StringUtils.hasText(description) ? description.strip() : null);

        // Every field exact except description: contains, whatever the case ("rent" finds "Rent March")
        ExampleMatcher matcher = ExampleMatcher.matching()
                .withIgnoreNullValues()
                .withMatcher("description", match -> match.contains().ignoreCase());
        return transactionRepository.findAll(Example.of(probe, matcher), pageable).map(TransactionResponse::from);
    }

    // Cursor feed (course page 13): newest first, then older than the cursor. One extra row is read to know
    // whether there is a next page, so nextCursor is null exactly on the last one
    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('ADMIN') or @accountAccess.isOwner(#iban, authentication)")
    public TransactionFeed feed(String iban, Long cursor, int limit) {
        Account account = accountService.getEntityByIban(iban);
        List<Transaction> rows = cursor == null
                ? transactionRepository.findByAccountIdOrderByIdDesc(account.getId(), Limit.of(limit + 1))
                : transactionRepository.findByAccountIdAndIdLessThanOrderByIdDesc(account.getId(), cursor,
                        Limit.of(limit + 1));

        boolean more = rows.size() > limit;
        List<Transaction> page = more ? rows.subList(0, limit) : rows;
        Long nextCursor = more ? page.getLast().getId() : null;
        return new TransactionFeed(page.stream().map(TransactionResponse::from).toList(), nextCursor);
    }

    // The two reads below are for other modules (the statement job), so they ask this service and not our
    // repository. No @PreAuthorize: the job runs on an @Async thread with no logged-in user, after
    // StatementService.request already checked the caller. Same idea as AccountService.getEntityByIban

    // The balance an account had just before a moment: the balanceAfter of the last movement before it, or 0
    @Transactional(readOnly = true)
    public BigDecimal balanceBefore(Long accountId, OffsetDateTime moment) {
        return transactionRepository.findFirstByAccountIdAndCreatedAtBeforeOrderByIdDesc(accountId, moment)
                .map(Transaction::getBalanceAfter)
                .orElse(BigDecimal.ZERO);
    }

    // The movements of an account between two moments, both included, oldest first
    @Transactional(readOnly = true)
    public List<Transaction> movementsBetween(Long accountId, OffsetDateTime from, OffsetDateTime to) {
        return transactionRepository.findByAccountIdAndCreatedAtBetweenOrderByIdAsc(accountId, from, to);
    }

    // A balance above this does not fit NUMERIC(19,2): PostgreSQL would refuse the write and the client would
    // get a 500 for something it did. Only money coming in can pass it, so withdrawals need no check
    private static final BigDecimal LARGEST_BALANCE = new BigDecimal("99999999999999999.99");

    // Refused before anything is written (409), like insufficient funds is refused before a withdrawal.
    // Package-private for TransferService, which checks the destination of a transfer with it
    static void requireRoomFor(Account account, BigDecimal amount) {
        if (account.getBalance().add(amount).compareTo(LARGEST_BALANCE) > 0) {
            throw new BusinessRuleException("Account " + account.getIban() + " cannot hold that much money");
        }
    }

    // A frozen or closed account keeps its money where it is: the request is understood but breaks a rule (409)
    static void requireActive(Account account) {
        if (account.getStatus() != AccountStatus.ACTIVE) {
            throw new BusinessRuleException("Account " + account.getIban() + " is " + account.getStatus()
                    + " and cannot move money");
        }
    }

    // Money that leaves an account by itself: a withdrawal or a card payment. Not enough money is a 422 that says
    // how much there is, and nothing is written
    private TransactionResponse debit(String iban, MovementRequest request, TransactionType type, UUID idempotencyKey) {
        Account account = accountService.getEntityByIban(iban);
        requireActive(account);
        // compareTo, not equals: BigDecimal equals also compares the scale
        if (account.getBalance().compareTo(amountOf(request)) < 0) {
            throw new InsufficientFundsException(account.getIban(), account.getBalance());
        }

        account.setBalance(account.getBalance().subtract(amountOf(request)));
        return TransactionResponse.from(record(account, type, request, idempotencyKey));
    }

    // A movement already made with this key on this account answers the request again and moves nothing. The key
    // must come back with the same movement: another type or amount is a client bug (422), as for transfers
    private Optional<TransactionResponse> previous(String iban, UUID idempotencyKey, TransactionType type,
                                                   MovementRequest request) {
        if (idempotencyKey == null) {
            return Optional.empty();
        }
        return transactionRepository.findByAccountIbanAndIdempotencyKey(Iban.normalize(iban), idempotencyKey)
                .map(done -> {
                    if (done.getType() != type || done.getAmount().compareTo(amountOf(request)) != 0) {
                        throw new IdempotencyKeyReusedException(idempotencyKey);
                    }
                    return TransactionResponse.from(done);
                });
    }

    // Always two decimals, like NUMERIC(19,2): the answer to the POST reads the same as a later GET. setScale
    // without rounding is safe because @Digits already refused a third decimal
    private static BigDecimal amountOf(MovementRequest request) {
        return request.amount().setScale(2);
    }

    // The ledger row keeps the balance right after the movement and the account's currency at that moment
    private Transaction record(Account account, TransactionType type, MovementRequest request, UUID idempotencyKey) {
        Transaction transaction = new Transaction();
        transaction.setAccount(account);
        transaction.setType(type);
        transaction.setAmount(amountOf(request));
        transaction.setBalanceAfter(account.getBalance());
        transaction.setCurrency(account.getCurrency());
        // Blank is no description: a row of spaces would look like data
        transaction.setDescription(StringUtils.hasText(request.description()) ? request.description().strip() : null);
        transaction.setIdempotencyKey(idempotencyKey);
        return transactionRepository.save(transaction);
    }
}
