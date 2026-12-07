import { httpResource } from '@angular/common/http';
import { Service } from '@angular/core';
import { AccountCurrency } from '../account/models';
import { ExchangeRatesResponse, TotalBalanceResponse } from './models';

// The only place of the web app that knows the URLs of the exchange rates and of the total balance.
// Any logged-in user may read the rates; the bank keeps each answer for a minute, so asking again
// within it costs nothing
@Service()
export class ExchangeApi {
  // As a resource, read again whenever the base changes; it must be called where inject() works
  ratesOf(base: () => AccountCurrency) {
    return httpResource<ExchangeRatesResponse>(() => `/api/exchange-rates?base=${base()}`);
  }

  // What a customer holds in all their open accounts, in one currency. The bank converts and adds up;
  // the web app only shows the number. Nothing is asked while customerId is undefined
  totalBalance(customerId: () => string | undefined, currency: () => AccountCurrency) {
    return httpResource<TotalBalanceResponse>(() => {
      const id = customerId();
      return id === undefined
        ? undefined
        : `/api/customers/${encodeURIComponent(id)}/total-balance?currency=${currency()}`;
    });
  }
}
