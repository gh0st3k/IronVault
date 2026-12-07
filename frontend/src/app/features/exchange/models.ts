import { AccountCurrency } from '../account/models';

// GET /api/exchange-rates?base=EUR: how much of each other currency one unit of the base buys, with
// four decimals. fetchedAt is when the bank's provider answered: a cached answer keeps that time
export interface ExchangeRatesResponse {
  readonly base: AccountCurrency;
  readonly rates: Readonly<Partial<Record<AccountCurrency, number>>>;
  readonly fetchedAt: string;
}

// GET /api/customers/{id}/total-balance?currency=EUR: the open accounts of a customer added up in one
// currency by the bank. accounts is how many it added up; fetchedAt is the time of the oldest rate it
// used, null when every account was already in that currency
export interface TotalBalanceResponse {
  readonly currency: AccountCurrency;
  readonly total: number;
  readonly accounts: number;
  readonly fetchedAt: string | null;
}
