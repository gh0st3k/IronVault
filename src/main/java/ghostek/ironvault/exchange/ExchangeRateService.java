package ghostek.ironvault.exchange;

import ghostek.ironvault.account.AccountCurrency;
import ghostek.ironvault.exchange.dto.ExchangeRatesResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Service
@RequiredArgsConstructor
public class ExchangeRateService {

    private final ExchangeRateClient client;

    // @Cacheable: the first call for a base runs the method and stores its answer in the "exchangeRates" cache,
    // with the base as the key; later calls get the stored answer without reaching the provider. The entries
    // expire after 60 s (spring.cache.caffeine.spec), so the rates are never more than a minute old.
    // A call that ends in an exception stores nothing, so the next request asks the provider again.
    // sync = true: requests that arrive together on an empty cache wait for one provider call instead of each
    // making its own
    @Cacheable(value = "exchangeRates", sync = true)
    public ExchangeRatesResponse getRates(AccountCurrency base) {
        return new ExchangeRatesResponse(base, client.fetchRates(base), OffsetDateTime.now(ZoneOffset.UTC));
    }

    // @CacheEvict, the other half of @Cacheable (course page 22): when the method returns, the "exchangeRates"
    // cache is emptied, so the next request asks the provider again. allEntries because there is one entry per
    // base, and a wrong rate seen from one base is wrong seen from the others too. Nothing to do in the body.
    // It works through the proxy like @Cacheable: the controller calls it, never this class itself
    @PreAuthorize("hasRole('ADMIN')")
    @CacheEvict(cacheNames = "exchangeRates", allEntries = true)
    public void forgetRates() {
    }
}
