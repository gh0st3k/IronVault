package ghostek.ironvault.transaction;

import ghostek.ironvault.account.Account;
import ghostek.ironvault.account.AccountService;
import ghostek.ironvault.account.AccountStatus;
import ghostek.ironvault.account.Iban;
import ghostek.ironvault.common.exception.BusinessRuleException;
import ghostek.ironvault.common.exception.InvalidInputException;
import ghostek.ironvault.common.exception.ResourceNotFoundException;
import ghostek.ironvault.transaction.dto.TransferRequest;
import ghostek.ironvault.transaction.dto.TransferResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

// A transfer is one @Transactional method (course page 23): both balances, the transfer row, both ledger rows
// and the event, all or nothing. Concurrent transfers on the same account are caught by @Version on Account:
// one commits, the other fails with 409 and moves nothing
@Service
@RequiredArgsConstructor
public class TransferService {

    private final TransferRepository transferRepository;
    private final TransactionRepository transactionRepository;
    // Accounts belong to another module: we ask its service for the entities, never its repository
    private final AccountService accountService;
    private final ApplicationEventPublisher eventPublisher;

    // Only the owner of the source account moves its money (#55); the destination may be anyone's.
    // #request.fromIban() reads the record's accessor from the method parameter
    @Transactional
    @PreAuthorize("@accountAccess.isOwner(#request.fromIban(), authentication)")
    public TransferResponse transfer(UUID idempotencyKey, TransferRequest request) {
        String fromIban = Iban.normalize(request.fromIban());
        String toIban = Iban.normalize(request.toIban());
        if (!Iban.isValid(toIban)) {
            throw new InvalidInputException("Destination IBAN " + toIban + " is not valid");
        }
        if (fromIban.equals(toIban)) {
            throw new InvalidInputException("An account cannot transfer money to itself");
        }
        // Two decimals, like the column; setScale without rounding is safe after @Digits
        BigDecimal amount = request.amount().setScale(2);

        // A replay of a request already served from this account: answer the original transfer, move nothing,
        // announce nothing. Two requests racing each other both miss here; the UNIQUE account and key then stop
        // the second insert, and TransferController answers it with the transfer that won
        Optional<Transfer> previous = transferRepository.findByFromAccountIbanAndIdempotencyKey(fromIban, idempotencyKey);
        if (previous.isPresent()) {
            return replay(previous.get(), idempotencyKey, fromIban, toIban, amount);
        }

        Account from = accountService.getEntityByIban(fromIban);
        Account to = accountService.getEntityByIban(toIban);
        TransactionService.requireActive(from);
        // The destination is usually someone else's: say it cannot receive, not what state it is in
        if (to.getStatus() != AccountStatus.ACTIVE) {
            throw new BusinessRuleException("The destination account cannot receive money");
        }
        // No currency exchange in a transfer: the request is understood but breaks a rule (409)
        if (from.getCurrency() != to.getCurrency()) {
            throw new BusinessRuleException("Account " + fromIban + " is in " + from.getCurrency() + " and account "
                    + toIban + " in " + to.getCurrency() + ": transfers need the same currency");
        }
        if (from.getBalance().compareTo(amount) < 0) {
            throw new InsufficientFundsException(fromIban, from.getBalance());
        }
        TransactionService.requireRoomFor(to, amount);

        // Managed entities: Hibernate writes both balances at commit, each checked against its @Version
        from.setBalance(from.getBalance().subtract(amount));
        to.setBalance(to.getBalance().add(amount));

        Transfer transfer = new Transfer();
        transfer.setIdempotencyKey(idempotencyKey);
        transfer.setFromAccount(from);
        transfer.setToAccount(to);
        transfer.setAmount(amount);
        transfer.setCurrency(from.getCurrency());
        transfer.setDescription(StringUtils.hasText(request.description()) ? request.description().strip() : null);
        transferRepository.save(transfer);

        writeLeg(from, TransactionType.TRANSFER_OUT, transfer, toIban);
        writeLeg(to, TransactionType.TRANSFER_IN, transfer, fromIban);

        eventPublisher.publishEvent(new TransferCompleted(transfer.getId(), fromIban, toIban,
                from.getCustomer().getId(), to.getCustomer().getId(), amount, transfer.getCurrency(),
                transfer.getCreatedAt()));
        return TransferResponse.from(transfer);
    }

    // For the loser of a race between two requests with the same key: its insert hit the UNIQUE key once the
    // winner committed, so the winner's transfer is there now. Its own transaction, since the loser's one is
    // already rolled back. Empty when no transfer has the key, so the caller keeps the original error
    @Transactional(readOnly = true)
    @PreAuthorize("@accountAccess.isOwner(#request.fromIban(), authentication)")
    public Optional<TransferResponse> replayAfterRace(UUID idempotencyKey, TransferRequest request) {
        String fromIban = Iban.normalize(request.fromIban());
        return transferRepository.findByFromAccountIbanAndIdempotencyKey(fromIban, idempotencyKey)
                .map(previous -> replay(previous, idempotencyKey, fromIban, Iban.normalize(request.toIban()),
                        request.amount().setScale(2)));
    }

    // Either side of the transfer or an admin; the accounts are read inside the transaction for the IBANs
    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('ADMIN') or @transferAccess.isParty(#id, authentication)")
    public TransferResponse getById(Long id) {
        return transferRepository.findById(id)
                .map(TransferResponse::from)
                .orElseThrow(() -> new ResourceNotFoundException("Transfer " + id + " not found"));
    }

    // The key must come back with the same transfer: same accounts and amount (the description is free text)
    private static TransferResponse replay(Transfer previous, UUID key, String fromIban, String toIban,
                                           BigDecimal amount) {
        boolean same = previous.getFromAccount().getIban().equals(fromIban)
                && previous.getToAccount().getIban().equals(toIban)
                && previous.getAmount().compareTo(amount) == 0;
        if (!same) {
            throw new IdempotencyKeyReusedException(key);
        }
        return TransferResponse.from(previous);
    }

    // One side of the transfer in the ledger: the balance right after it, the other account and the transfer id
    private void writeLeg(Account account, TransactionType type, Transfer transfer, String counterpartyIban) {
        Transaction leg = new Transaction();
        leg.setAccount(account);
        leg.setType(type);
        leg.setAmount(transfer.getAmount());
        leg.setBalanceAfter(account.getBalance());
        leg.setCurrency(account.getCurrency());
        leg.setCounterpartyIban(counterpartyIban);
        leg.setDescription(transfer.getDescription());
        leg.setTransferId(transfer.getId());
        transactionRepository.save(leg);
    }
}
