package ghostek.ironvault.transaction;

import ghostek.ironvault.account.Account;
import ghostek.ironvault.account.AccountService;
import ghostek.ironvault.account.AccountStatus;
import ghostek.ironvault.common.exception.BusinessRuleException;
import ghostek.ironvault.transaction.dto.MovementRequest;
import ghostek.ironvault.transaction.dto.TransactionResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// Every movement of money changes a balance and writes its ledger row in the same transaction (course page
// 23): both happen or neither does. Two movements on one account at the same time are caught by @Version on
// Account: the second commit fails and the client gets 409, never a lost update
@Service
@RequiredArgsConstructor
public class TransactionService {

    private final TransactionRepository transactionRepository;
    // Accounts belong to another module: we ask its service for the entity, never its repository
    private final AccountService accountService;

    // Money moves only by its owner's hand (#55): an admin can read every account but not empty one
    @Transactional
    @PreAuthorize("@accountAccess.isOwner(#iban, authentication)")
    public TransactionResponse deposit(String iban, MovementRequest request) {
        Account account = accountService.getEntityByIban(iban);
        requireActive(account);

        // No save(): the account is managed, so Hibernate writes the new balance when the transaction commits
        account.setBalance(account.getBalance().add(request.amount()));
        return TransactionResponse.from(record(account, TransactionType.DEPOSIT, request));
    }

    // A frozen or closed account keeps its money where it is: the request is understood but breaks a rule (409)
    private static void requireActive(Account account) {
        if (account.getStatus() != AccountStatus.ACTIVE) {
            throw new BusinessRuleException("Account " + account.getIban() + " is " + account.getStatus()
                    + " and cannot move money");
        }
    }

    // The ledger row keeps the balance right after the movement and the account's currency at that moment
    private Transaction record(Account account, TransactionType type, MovementRequest request) {
        Transaction transaction = new Transaction();
        transaction.setAccount(account);
        transaction.setType(type);
        transaction.setAmount(request.amount());
        transaction.setBalanceAfter(account.getBalance());
        transaction.setCurrency(account.getCurrency());
        transaction.setDescription(request.description());
        return transactionRepository.save(transaction);
    }
}
