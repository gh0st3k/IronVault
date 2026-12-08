package ghostek.ironvault.statement;

import ghostek.ironvault.common.exception.ResourceNotFoundException;
import ghostek.ironvault.transaction.Transaction;
import ghostek.ironvault.transaction.TransactionService;
import lombok.RequiredArgsConstructor;
import org.springframework.resilience.annotation.ConcurrencyLimit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

// Works out the figures of a statement from the ledger. Its own bean so that each method runs in its own
// transaction when the background job calls it: if fill fails and rolls back, markFailed can still save
@Component
@RequiredArgsConstructor
public class StatementCalculator {

    private final StatementRepository statementRepository;
    // The ledger belongs to the transaction module: we ask its service, never its repository
    private final TransactionService transactionService;

    // The statement is changed inside the transaction, so Hibernate writes the changes at commit (dirty
    // checking) without a save call.
    // @ConcurrencyLimit (course page 29, the bulkhead): at most app.statements.max-concurrent months are read at the
    // same time, however many statements were asked for. Here because this is where the month's movements are read,
    // and StatementGenerator, another bean, calls it, so the proxy applies. It works with @Async: the request already
    // got its 202, and the job's thread waits here for a free place, in the default BLOCK policy. Spring puts this
    // advice before the one of @Transactional, so a waiting thread holds no database connection
    @ConcurrencyLimit(limitString = "${app.statements.max-concurrent}")
    @Transactional
    public void fill(Long statementId) {
        Statement statement = findStatement(statementId);
        Long accountId = statement.getAccount().getId();

        // The month in UTC, like every time we store. Between includes both ends, so the end is the last
        // microsecond of the month (PostgreSQL keeps microseconds)
        OffsetDateTime start = statement.getMonth().atStartOfDay().atOffset(ZoneOffset.UTC);
        OffsetDateTime end = start.plusMonths(1).minusNanos(1_000);

        BigDecimal opening = transactionService.balanceBefore(accountId, start);
        List<Transaction> movements = transactionService.movementsBetween(accountId, start, end);

        // Amounts are always positive: the type says whether the money came in or went out
        BigDecimal totalIn = BigDecimal.ZERO;
        BigDecimal totalOut = BigDecimal.ZERO;
        for (Transaction movement : movements) {
            if (movement.getType().isDebit()) {
                totalOut = totalOut.add(movement.getAmount());
            } else {
                totalIn = totalIn.add(movement.getAmount());
            }
        }
        // Each movement keeps the balance after it, so the last one of the month is the closing balance
        BigDecimal closing = movements.isEmpty() ? opening : movements.getLast().getBalanceAfter();

        statement.setOpeningBalance(opening);
        statement.setTotalIn(totalIn);
        statement.setTotalOut(totalOut);
        statement.setClosingBalance(closing);
        statement.setMovementCount(movements.size());
        statement.setStatus(StatementStatus.READY);
        statement.setReadyAt(OffsetDateTime.now(ZoneOffset.UTC));
    }

    @Transactional
    public void markFailed(Long statementId) {
        statementRepository.findById(statementId)
                .ifPresent(statement -> statement.setStatus(StatementStatus.FAILED));
    }

    // For StatementCleanupJob: a statement still PENDING long after it was asked for lost its job (the
    // application stopped before it ran), so it ends FAILED and the client can ask again. A job finishing at
    // this very moment may still win and leave it READY; it had been waiting for minutes, so no lock
    @Transactional
    public int failPendingCreatedBefore(OffsetDateTime before) {
        List<Statement> stuck = statementRepository.findByStatusAndCreatedAtBefore(StatementStatus.PENDING, before);
        stuck.forEach(statement -> statement.setStatus(StatementStatus.FAILED));
        return stuck.size();
    }

    private Statement findStatement(Long id) {
        return statementRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Statement " + id + " not found"));
    }
}
