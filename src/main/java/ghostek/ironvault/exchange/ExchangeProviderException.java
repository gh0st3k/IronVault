package ghostek.ironvault.exchange;

// The exchange rate provider did not answer. A temporary failure: asking again may work
public class ExchangeProviderException extends RuntimeException {

    public ExchangeProviderException(String message) {
        super(message);
    }
}
