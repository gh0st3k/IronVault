// The account records of the API, field by field (account/dto and customer/dto in the backend).
// Amounts arrive as JSON numbers with two decimals and dates as ISO 8601 strings

export type AccountType = 'CHECKING' | 'SAVINGS';
export type AccountCurrency = 'EUR' | 'USD' | 'GBP';
export type AccountStatus = 'ACTIVE' | 'FROZEN' | 'CLOSED';

export const ACCOUNT_TYPES: readonly AccountType[] = ['CHECKING', 'SAVINGS'];
export const ACCOUNT_CURRENCIES: readonly AccountCurrency[] = ['EUR', 'USD', 'GBP'];

export interface AccountResponse {
  readonly iban: string;
  readonly type: AccountType;
  readonly currency: AccountCurrency;
  readonly balance: number;
  readonly status: AccountStatus;
  readonly createdAt: string;
}

// The body of POST /api/customers/{id}/accounts
export interface AccountRequest {
  readonly type: AccountType;
  readonly currency: AccountCurrency;
}

// One row of GET /api/customers, the administrator's list: closedAt is null while the customer is active
export interface CustomerSummary {
  readonly id: number;
  readonly firstName: string;
  readonly closedAt: string | null;
}
