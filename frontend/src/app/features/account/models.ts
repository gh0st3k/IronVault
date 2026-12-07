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

// The body of PUT /api/accounts/{iban}/status, the whole new status: an administrator freezes an
// account or makes it active again. Closing is not a status to send: it is DELETE
export interface AccountStatusRequest {
  readonly status: Exclude<AccountStatus, 'CLOSED'>;
}

// How the screens name the values of the API, in sentence case
export const ACCOUNT_TYPE_LABELS: Readonly<Record<AccountType, string>> = {
  CHECKING: 'Checking',
  SAVINGS: 'Savings',
};

export const ACCOUNT_CURRENCY_LABELS: Readonly<Record<AccountCurrency, string>> = {
  EUR: 'EUR, euro',
  USD: 'USD, US dollar',
  GBP: 'GBP, pound sterling',
};

export const ACCOUNT_STATUS_LABELS: Readonly<Record<AccountStatus, string>> = {
  ACTIVE: 'Active',
  FROZEN: 'Frozen',
  CLOSED: 'Closed',
};

// One row of GET /api/customers, the administrator's list: closedAt is null while the customer is active
export interface CustomerSummary {
  readonly id: number;
  readonly firstName: string;
  readonly closedAt: string | null;
}
