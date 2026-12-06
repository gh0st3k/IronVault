import { AccountCurrency } from '../account/models';

// GET /api/exchange-rates?base=EUR: how much of each other currency one unit of the base buys, with
// four decimals. fetchedAt is when the bank's provider answered: a cached answer keeps that time
export interface ExchangeRatesResponse {
  readonly base: AccountCurrency;
  readonly rates: Readonly<Partial<Record<AccountCurrency, number>>>;
  readonly fetchedAt: string;
}
