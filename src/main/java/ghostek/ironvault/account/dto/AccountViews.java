package ghostek.ironvault.account.dto;

// Empty marker interfaces for @JsonView: each one names a way of writing an account as JSON.
// Detail extends Summary, so the detail view also carries every summary field
public final class AccountViews {

    // What a list needs to show each account in a row
    public interface Summary {
    }

    // One account on its own: the summary plus when it was opened and whose it is
    public interface Detail extends Summary {
    }

    private AccountViews() {
    }
}
