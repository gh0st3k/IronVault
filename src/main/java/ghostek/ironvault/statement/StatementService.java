package ghostek.ironvault.statement;

import ghostek.ironvault.account.Account;
import ghostek.ironvault.account.AccountService;
import ghostek.ironvault.common.exception.BusinessRuleException;
import ghostek.ironvault.common.exception.InvalidInputException;
import ghostek.ironvault.common.exception.ResourceNotFoundException;
import ghostek.ironvault.statement.dto.StatementResponse;
import ghostek.ironvault.statement.dto.StatementV2Response;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class StatementService {

    // The access rules, written once and shared by both versions of each read, so 2.0 can never be weaker
    private static final String OWNER_OF_ACCOUNT_OR_ADMIN =
            "hasRole('ADMIN') or @accountAccess.isOwner(#iban, authentication)";
    private static final String OWNER_OF_STATEMENT_OR_ADMIN =
            "hasRole('ADMIN') or @statementAccess.isOwner(#id, authentication)";

    private final StatementRepository statementRepository;
    // Accounts are looked up through their service, which also normalizes the IBAN and answers 404
    private final AccountService accountService;
    private final StatementGenerator statementGenerator;

    // Only the account's owner or an admin, the same rule as reading the account.
    // No @Transactional on purpose: save() commits on its own before the job starts, so the job's thread always
    // finds the row. Inside one transaction the job could look for the row before it was committed
    @PreAuthorize(OWNER_OF_ACCOUNT_OR_ADMIN)
    public StatementResponse request(String iban, YearMonth month) {
        // The current month is allowed (a statement so far); a month that has not started has nothing to show
        if (month.isAfter(YearMonth.now(ZoneOffset.UTC))) {
            throw new InvalidInputException("Month " + month + " has not started yet");
        }
        Account account = accountService.getEntityByIban(iban);

        // The same statement still being built: answer with it, same 202 and Location, and start no other job.
        // Only PENDING is reused: a READY one is built again because the month so far keeps growing, and a
        // FAILED one must be retried. Two requests at the very same instant may still both create a row: there is
        // no unique constraint or lock, and a spare statement is harmless
        Optional<Statement> pending = statementRepository.findFirstByAccountIdAndMonthAndStatusOrderByIdDesc(
                account.getId(), month.atDay(1), StatementStatus.PENDING);
        if (pending.isPresent()) {
            return StatementResponse.from(pending.get());
        }

        Statement statement = new Statement();
        statement.setAccount(account);
        statement.setMonth(month.atDay(1));
        statement.setStatus(StatementStatus.PENDING);
        // createdAt is set by @CreationTimestamp
        Statement saved = statementRepository.save(statement);

        // Returns at once: the figures are worked out on another thread
        statementGenerator.generate(saved.getId());
        return StatementResponse.from(saved);
    }

    // The statements of an account, newest first, whatever their status; an empty page when there is none.
    // The same access rule as asking for one
    @Transactional(readOnly = true)
    @PreAuthorize(OWNER_OF_ACCOUNT_OR_ADMIN)
    public Page<StatementResponse> list(String iban, Pageable pageable) {
        return newestFirst(iban, pageable).map(StatementResponse::from);
    }

    // The same page in version 2.0, built inside the transaction because it reads the account's currency
    @Transactional(readOnly = true)
    @PreAuthorize(OWNER_OF_ACCOUNT_OR_ADMIN)
    public Page<StatementV2Response> listV2(String iban, Pageable pageable) {
        return newestFirst(iban, pageable).map(StatementV2Response::from);
    }

    // readOnly: no dirty checking. The transaction keeps the session open to read the LAZY account's IBAN
    @Transactional(readOnly = true)
    @PreAuthorize(OWNER_OF_STATEMENT_OR_ADMIN)
    public StatementResponse getById(Long id) {
        return StatementResponse.from(find(id));
    }

    @Transactional(readOnly = true)
    @PreAuthorize(OWNER_OF_STATEMENT_OR_ADMIN)
    public StatementV2Response getByIdV2(Long id) {
        return StatementV2Response.from(find(id));
    }

    // A statement is a report the bank can build again at any time, so its owner may delete it, and the row really
    // goes. That is why a second DELETE is 404 and not 204 as closing an account: there the record stays and keeps
    // answering, here nothing is left to answer for. A PENDING one is refused: its job is about to write the figures.
    // If the job was lost, the cleanup turns it FAILED after a few minutes and it can be deleted then
    @Transactional
    @PreAuthorize(OWNER_OF_STATEMENT_OR_ADMIN)
    public void delete(Long id) {
        Statement statement = find(id);
        if (statement.getStatus() == StatementStatus.PENDING) {
            throw new BusinessRuleException("Statement " + id + " is still being built and cannot be deleted");
        }
        statementRepository.delete(statement);
    }

    // Removes the FAILED statements created more than 7 days ago (UTC) and says how many. READY and PENDING ones are
    // never touched, whatever their age. No @PreAuthorize: only the nightly StatementPurgeJob calls it, with no
    // caller, and no endpoint reaches it
    @Transactional
    public long purgeFailed() {
        OffsetDateTime weekAgo = OffsetDateTime.now(ZoneOffset.UTC).minusDays(7);
        return statementRepository.deleteByStatusAndCreatedAtBefore(StatementStatus.FAILED, weekAgo);
    }

    // The client's sort is ignored, as in the audit log
    private Page<Statement> newestFirst(String iban, Pageable pageable) {
        Account account = accountService.getEntityByIban(iban);
        Pageable byNewest = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                Sort.by(Sort.Direction.DESC, "id"));
        return statementRepository.findByAccountId(account.getId(), byNewest);
    }

    private Statement find(Long id) {
        return statementRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Statement " + id + " not found"));
    }
}
