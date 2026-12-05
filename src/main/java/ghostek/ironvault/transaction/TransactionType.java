package ghostek.ironvault.transaction;

// A transfer is two movements, one on each account: TRANSFER_OUT takes the money, TRANSFER_IN receives it
public enum TransactionType {
    DEPOSIT,
    WITHDRAWAL,
    TRANSFER_IN,
    TRANSFER_OUT,
    CARD_PAYMENT,
    AUTOMATED_PAYMENT;

    // The amount is always positive, so the type says whether the money leaves the account
    public boolean isDebit() {
        return switch (this) {
            case WITHDRAWAL, TRANSFER_OUT, CARD_PAYMENT, AUTOMATED_PAYMENT -> true;
            case DEPOSIT, TRANSFER_IN -> false;
        };
    }
}
