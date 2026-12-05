package ghostek.ironvault.account;

// Published when an account is closed. The cards module listens to it, so accounts do not need to know cards
public record AccountClosed(Long accountId) {
}
