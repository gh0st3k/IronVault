package ghostek.ironvault.mcp;

import ghostek.ironvault.account.AccountService;
import ghostek.ironvault.account.dto.AccountResponse;
import ghostek.ironvault.card.CardService;
import ghostek.ironvault.card.dto.CardV2Response;
import ghostek.ironvault.transaction.TransactionService;
import ghostek.ironvault.transaction.dto.TransactionResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

// The bank seen by an AI agent (course page 28, access layer 4): one more adapter in front of the same services
// as REST. /mcp goes through the same SecurityFilterChain, so the caller's token is in the SecurityContextHolder
// and the services' @PreAuthorize decides: another customer's IBAN is refused and reaches the agent as a tool
// error, never as data. Read-only tools: nothing here moves money
@Component
@RequiredArgsConstructor
public class BankMcpTools {

    private static final int DEFAULT_LIMIT = 5;
    private static final int MAX_LIMIT = 20;

    private final AccountService accountService;
    private final TransactionService transactionService;
    private final CardService cardService;

    // In MCP the description is part of the contract: the agent reads it to decide when to call the tool.
    // The hints tell the client that the tool only reads, so it need not ask the user before calling it;
    // left out, the annotation says the opposite (readOnlyHint false, destructiveHint true)
    @McpTool(name = "get_balance",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false,
                    idempotentHint = true, openWorldHint = false),
            description = "Get the current balance of one bank account of the signed-in customer, with its "
                    + "currency, type and status. Use it when the user asks how much money is in an account. "
                    + "Needs the account's IBAN.")
    public Balance getBalance(
            @McpToolParam(description = "IBAN of the account, for example ES8099990001450000000001")
            String iban) {
        return Balance.from(accountService.getByIban(iban));
    }

    // Only reads too: the same hints as get_balance
    @McpTool(name = "list_recent_transactions",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false,
                    idempotentHint = true, openWorldHint = false),
            description = "List the most recent movements of one bank account of the signed-in customer, newest "
                    + "first: deposits, withdrawals and transfers in and out, each with its amount and the "
                    + "balance right after it. Use it when the user asks what happened in an account lately.")
    public List<Movement> listRecentTransactions(
            @McpToolParam(description = "IBAN of the account, for example ES8099990001450000000001")
            String iban,
            @McpToolParam(description = "How many movements to return, from 1 to 20. 5 when left out",
                    required = false)
            Integer limit) {
        int rows = limit == null ? DEFAULT_LIMIT : limit;
        // An exception becomes a tool error for the agent, with this message
        if (rows < 1 || rows > MAX_LIMIT) {
            throw new IllegalArgumentException("limit must be between 1 and " + MAX_LIMIT);
        }
        return transactionService.feed(iban, null, rows).data().stream()
                .map(Movement::from)
                .toList();
    }

    // The first tool an agent needs: the others ask for an IBAN, and this one gives the caller's IBANs. No parameter:
    // the customer comes from the token, whose sub is the customer id, and listByCustomer's @PreAuthorize still
    // decides. An administrator's sub is "admin", not a customer: it owns no accounts, so the answer is empty
    @McpTool(name = "list_accounts",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false,
                    idempotentHint = true, openWorldHint = false),
            description = "List the bank accounts of the signed-in customer, each with its IBAN, type, currency, "
                    + "balance and status. Call it first when the user does not give an IBAN, then use the IBAN "
                    + "with get_balance or list_recent_transactions.")
    public List<Balance> listAccounts() {
        return callerCustomerId()
                .map(customerId -> accountService.listByCustomer(customerId).stream().map(Balance::from).toList())
                .orElse(List.of());
    }

    // The same rules as GET /api/customers/{customerId}/cards in 2.0: the caller's id from the token, and
    // listByCustomerV2's @PreAuthorize decides. The masked number only, never the full one
    @McpTool(name = "list_cards",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false,
                    idempotentHint = true, openWorldHint = false),
            description = "List the cards of the signed-in customer, each with its masked number, status (ACTIVE, "
                    + "BLOCKED or CANCELLED), daily limit with its currency and the IBAN of its account. Use it "
                    + "when the user asks about their cards, for example whether one is blocked.")
    public List<CardSummary> listCards() {
        return callerCustomerId()
                .map(customerId -> cardService.listByCustomerV2(customerId).stream().map(CardSummary::from).toList())
                .orElse(List.of());
    }

    // The token's sub is the customer id, or "admin" for the administrator, who is not a customer and owns no
    // accounts or cards: empty for it, so the tools answer an empty list instead of failing on the number
    private static Optional<Long> callerCustomerId() {
        Authentication caller = SecurityContextHolder.getContext().getAuthentication();
        boolean admin = caller.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()));
        return admin ? Optional.empty() : Optional.of(Long.valueOf(caller.getName()));
    }

    // What get_balance and list_accounts answer: only what an agent needs, no ids or owner
    public record Balance(String iban, String type, String currency, BigDecimal balance, String status) {
        static Balance from(AccountResponse account) {
            return new Balance(account.iban(), account.type().name(), account.currency().name(), account.balance(),
                    account.status().name());
        }
    }

    // One card as list_cards answers it: the masked number, never the full one
    public record CardSummary(String maskedNumber, String status, BigDecimal dailyLimit, String currency,
                              String accountIban) {
        static CardSummary from(CardV2Response card) {
            return new CardSummary(card.maskedNumber(), card.status().name(), card.dailyLimit().amount(),
                    card.dailyLimit().currency().name(), card.accountIban());
        }
    }

    // One movement as list_recent_transactions answers it
    public record Movement(String type, BigDecimal amount, BigDecimal balanceAfter,
                           String description, OffsetDateTime createdAt) {
        static Movement from(TransactionResponse movement) {
            return new Movement(movement.type().name(), movement.amount(), movement.balanceAfter(),
                    movement.description(), movement.createdAt());
        }
    }
}
