package ghostek.ironvault.customer;

import ghostek.ironvault.account.AccountCurrency;
import ghostek.ironvault.account.AccountService;
import ghostek.ironvault.account.AccountType;
import ghostek.ironvault.account.dto.AccountRequest;
import ghostek.ironvault.transaction.TransactionService;
import ghostek.ironvault.transaction.dto.MovementRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

// Gives a new customer money to try the bank: a EUR current account with the welcome amount, deposited as a
// normal movement so the ledger check still adds up
@Service
public class WelcomeCredit {

    private final AccountService accountService;
    private final TransactionService transactionService;
    private final BigDecimal amount;

    // @Value reads app.welcome-credit.amount from application.properties
    public WelcomeCredit(AccountService accountService, TransactionService transactionService,
                         @Value("${app.welcome-credit.amount}") BigDecimal amount) {
        this.accountService = accountService;
        this.transactionService = transactionService;
        this.amount = amount;
    }

    // Joins the caller's transaction, so if the deposit fails the registration is rolled back too. An amount of
    // 0 turns the credit off: no account is opened
    @Transactional
    public void grant(Long customerId) {
        if (amount.signum() <= 0) {
            return;
        }
        as(customerId, () -> {
            String iban = accountService.open(customerId, new AccountRequest(AccountType.CHECKING, AccountCurrency.EUR))
                    .iban();
            transactionService.deposit(iban, null, new MovementRequest(amount, "Welcome credit"));
        });
    }

    // The services check who is calling (@PreAuthorize): run the call as that customer, as a token would, with
    // their id as the name and the CUSTOMER role, and leave no one logged in afterwards
    private static void as(Long customerId, Runnable call) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(String.valueOf(customerId),
                null, List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"))));
        SecurityContextHolder.setContext(context);
        try {
            call.run();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
