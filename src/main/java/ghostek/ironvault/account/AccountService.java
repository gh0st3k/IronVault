package ghostek.ironvault.account;

import ghostek.ironvault.account.dto.AccountRequest;
import ghostek.ironvault.account.dto.AccountResponse;
import ghostek.ironvault.account.dto.AccountTotal;
import ghostek.ironvault.common.exception.BusinessRuleException;
import ghostek.ironvault.common.exception.InvalidInputException;
import ghostek.ironvault.common.exception.ResourceNotFoundException;
import ghostek.ironvault.customer.Customer;
import ghostek.ironvault.customer.CustomerService;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Example;
import org.springframework.data.domain.ExampleMatcher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class AccountService {

    private final AccountRepository accountRepository;
    // Customers belong to another module: we ask its service, never its repository
    private final CustomerService customerService;
    // Closing an account is announced as an event: the cards module cancels its cards and the standing orders
    // module its orders, without this service depending on them (both already depend on this one)
    private final ApplicationEventPublisher eventPublisher;

    // The customer lookup and the insert run in one transaction. The sequence is the exception: PostgreSQL
    // never gives a number back, so a failed insert only leaves a gap in the account numbers.
    // @PreAuthorize: only the customer themselves (the token's sub is the customer id) or an admin. Anyone else
    // gets 403 before the method runs, even for an id that does not exist, so the answer does not tell which
    // ids exist. #customerId is the parameter, authentication the caller
    // @CacheEvict (course page 22): a new account changes the count and the totals at once, so the cached totals
    // are dropped when it is saved. allEntries because totals() has no parameters: the cache holds one entry
    @Transactional
    @PreAuthorize("hasRole('ADMIN') or #customerId.toString() == authentication.name")
    @CacheEvict(cacheNames = "accountTotals", allEntries = true)
    public AccountResponse open(Long customerId, AccountRequest request) {
        // Locked until the account is saved: a close of this customer at the same moment cannot pass its check
        // for open accounts in between
        Customer customer = customerService.getByIdForShare(customerId);
        // A closed customer keeps its row, so the lookup still finds it: the request is understood but breaks a rule
        if (customer.isClosed()) {
            throw new BusinessRuleException("Customer " + customerId + " is closed and cannot open accounts");
        }

        Account account = new Account();
        account.setIban(Iban.generate(accountRepository.nextAccountNumber()));
        account.setCustomer(customer);
        account.setType(request.type());
        account.setCurrency(request.currency());
        account.setBalance(BigDecimal.ZERO);
        account.setStatus(AccountStatus.ACTIVE);
        // createdAt is set by @CreationTimestamp, version by Hibernate

        return AccountResponse.from(accountRepository.save(account));
    }

    // How much money the bank holds per currency, for an administrator: the active and frozen accounts, the rule of
    // a customer's total balance. A currency without such an account is not in the list.
    // @Cacheable (course page 22): an overview no payment depends on, so it is kept in the "accountTotals" cache
    // and the grouped query runs at most once a minute (the 60 s of spring.cache.caffeine.spec). Opening, closing
    // and freezing accounts empty it; deposits, withdrawals and transfers live in the transaction module and do
    // not, so a total can be up to a minute old after one. @PreAuthorize is checked before the cache: a customer
    // gets 403 even when the totals are stored
    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('ADMIN')")
    @Cacheable("accountTotals")
    public List<AccountTotal> totals() {
        return accountRepository.totalsPerCurrencyExcept(AccountStatus.CLOSED);
    }

    // Every account of the bank for an administrator, with optional filters (Query by Example, course page 12): a
    // probe account holds the given status, type and currency, and withIgnoreNullValues leaves the null ones out of
    // the query, so no filter means every account, the closed ones too. Account has no primitive field and no
    // default value (version and balance are objects and stay null in a new probe): a primitive or a default would
    // become a filter nobody asked for. Always by id, whatever sort the client sends, as the card search.
    // AccountResponse reads only the owner's id, which Hibernate knows without loading the customer: a page is two
    // queries, the page and its count
    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('ADMIN')")
    public Page<AccountResponse> search(AccountStatus status, AccountType type, AccountCurrency currency,
                                        Pageable pageable) {
        Account probe = new Account();
        probe.setStatus(status);
        probe.setType(type);
        probe.setCurrency(currency);
        ExampleMatcher matcher = ExampleMatcher.matching().withIgnoreNullValues();
        Pageable byId = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by("id"));
        return accountRepository.findAll(Example.of(probe, matcher), byId).map(AccountResponse::from);
    }

    // readOnly: no dirty checking, Hibernate does not keep copies of the loaded entities to compare on exit.
    // The owner is not in the path, so the rule asks a bean: @accountAccess is a bean reference of Spring's
    // expression language (SpEL), the AccountAccess component. Anyone but the owner or an admin gets 403, even
    // for an unknown IBAN
    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('ADMIN') or @accountAccess.isOwner(#iban, authentication)")
    public AccountResponse getByIban(String iban) {
        return AccountResponse.from(getEntityByIban(iban));
    }

    // An unknown customer is a 404 (only an admin gets that far); a customer without accounts is an empty list,
    // not an error. Same access rule as open
    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('ADMIN') or #customerId.toString() == authentication.name")
    public List<AccountResponse> listByCustomer(Long customerId) {
        customerService.getById(customerId);
        return accountRepository.findByCustomerIdOrderByIdAsc(customerId).stream()
                .map(AccountResponse::from)
                .toList();
    }

    // The account stays for its history, with status CLOSED. Only an empty account can close: the money must
    // be moved out first. Closing twice changes nothing (DELETE is idempotent), not even closedAt.
    // Only the owner or an admin, the same rule as reading.
    // @EventListener methods run synchronously, inside this transaction: if cancelling a card fails, the
    // account is not closed either
    // A closed account leaves the totals, so they are dropped from the cache as in open
    @Transactional
    @PreAuthorize("hasRole('ADMIN') or @accountAccess.isOwner(#iban, authentication)")
    @CacheEvict(cacheNames = "accountTotals", allEntries = true)
    public void close(String iban) {
        // FOR UPDATE from the first read: a card issued at the same moment waits for this close and then finds
        // the account CLOSED (409). Same normalization and 404 as getEntityByIban
        String normalized = Iban.normalize(iban);
        Account account = accountRepository.findByIbanForUpdate(normalized)
                .orElseThrow(() -> new ResourceNotFoundException("Account " + normalized + " not found"));
        if (account.getStatus() == AccountStatus.CLOSED) {
            return;
        }
        // While frozen nothing about the account changes, so it cannot be closed either: a closed account can never
        // be unfrozen, and the owner would end the freeze on their own. The administrator unfreezes it first
        if (account.getStatus() == AccountStatus.FROZEN) {
            throw new BusinessRuleException("Account " + account.getIban() + " is frozen and cannot be closed");
        }
        // compareTo, not equals: BigDecimal equals also compares the scale, and 0.00 is not equal to 0
        if (account.getBalance().compareTo(BigDecimal.ZERO) != 0) {
            throw new BusinessRuleException("Account " + account.getIban() + " has a balance and cannot be closed");
        }

        // No save(): the account is managed, so Hibernate writes the change when the transaction commits
        account.setStatus(AccountStatus.CLOSED);
        account.setClosedAt(OffsetDateTime.now());
        eventPublisher.publishEvent(new AccountClosed(account.getId()));
    }

    // Freezing stops an account under suspicion: deposits, withdrawals, transfers in and out and new cards
    // already refuse any account that is not ACTIVE (409), so nothing else has to change. Admins only, not even
    // the owner (course page 26). The same status again changes nothing and answers 200, so repeating the PUT is
    // safe. CLOSED is final (409), and CLOSED in the body is 400: closing has its own endpoint, DELETE
    // The status decides which accounts the totals count, so a change of status drops the cached totals too
    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    @CacheEvict(cacheNames = "accountTotals", allEntries = true)
    public AccountResponse changeStatus(String iban, AccountStatus newStatus) {
        if (newStatus == AccountStatus.CLOSED) {
            throw new InvalidInputException("An account is closed with DELETE /api/accounts/{iban}, not with a status");
        }
        Account account = getEntityByIban(iban);
        if (account.getStatus() == AccountStatus.CLOSED) {
            throw new BusinessRuleException("Account " + account.getIban() + " is closed and cannot change its status");
        }

        // No save(): the account is managed, so Hibernate writes the change when the transaction commits
        account.setStatus(newStatus);
        return AccountResponse.from(account);
    }

    // Like getEntityByIban, with FOR SHARE: for CardService.issue. A close at the same moment waits for the
    // card to be inserted, and then its AccountClosed listener cancels that card too
    public Account getEntityByIbanForShare(String iban) {
        String normalized = Iban.normalize(iban);
        return accountRepository.findByIbanForShare(normalized)
                .orElseThrow(() -> new ResourceNotFoundException("Account " + normalized + " not found"));
    }

    // Returns the entity for the other services of our modules (cards, transactions), which change it inside
    // their own transaction. No readOnly here: it would be the caller's transaction that decides
    public Account getEntityByIban(String iban) {
        // Clients may write the IBAN with spaces or in lowercase; it is stored in one form only
        String normalized = Iban.normalize(iban);
        return accountRepository.findByIban(normalized)
                .orElseThrow(() -> new ResourceNotFoundException("Account " + normalized + " not found"));
    }
}
