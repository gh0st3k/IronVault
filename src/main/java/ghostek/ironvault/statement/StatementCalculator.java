package ghostek.ironvault.statement;

import ghostek.ironvault.common.exception.ResourceNotFoundException;
import ghostek.ironvault.transaction.Transaction;
import ghostek.ironvault.transaction.TransactionRepository;
import lombok.RequiredArgsConstructor;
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
    private final TransactionRepository transactionRepository;

    // The statement is changed inside the transaction, so Hibernate writes the changes at commit (dirty
    // checking) without a save call
    @Transactional
    public void fill(Long statementId) {
        Statement statement = findStatement(statementId);
        Long accountId = statement.getAccount().getId();

        // The month in UTC, like every time we store. Between includes both ends, so the end is the last
        // microsecond of the month (PostgreSQL keeps microseconds)
        OffsetDateTime start = statement.getMonth().atStartOfDay().atOffset(ZoneOffset.UTC);
        OffsetDateTime end = start.plusMonths(1).minusNanos(1_000);

        BigDecimal opening = transactionRepository
                .findFirstByAccountIdAndCreatedAtBeforeOrderByIdDesc(accountId, start)
                .map(Transaction::getBalanceAfter)
                .orElse(BigDecimal.ZERO);
        List<Transaction> movements =
                transactionRepository.findByAccountIdAndCreatedAtBetweenOrderByIdAsc(accountId, start, end);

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

    private Statement findStatement(Long id) {
        return statementRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Statement " + id + " not found"));
    }
}
