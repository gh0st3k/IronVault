package ghostek.ironvault.account;

// Published when an account is closed. The cards and the standing orders listen to it, so accounts do not need to
// know either of them
public record AccountClosed(Long accountId) {
}
