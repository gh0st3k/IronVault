import { httpResource } from '@angular/common/http';
import { Service } from '@angular/core';
import { AccountCurrency } from '../account/models';
import { ExchangeRatesResponse } from './models';

// The only place of the web app that knows the URL of the exchange rates. Any logged-in user may read
// them; the bank keeps each answer for a minute, so asking again within it costs nothing
@Service()
export class ExchangeApi {
  // As a resource, read again whenever the base changes; it must be called where inject() works
  ratesOf(base: () => AccountCurrency) {
    return httpResource<ExchangeRatesResponse>(() => `/api/exchange-rates?base=${base()}`);
  }
}
