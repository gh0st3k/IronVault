import { AccountCurrency } from '../account/models';

// The money records of the API, field by field (transaction/dto in the backend). Amounts are always
// positive JSON numbers with two decimals; the type says whether the money came in or went out

export type TransactionType =
  | 'DEPOSIT'
  | 'WITHDRAWAL'
  | 'TRANSFER_IN'
  | 'TRANSFER_OUT'
  | 'CARD_PAYMENT'
  | 'AUTOMATED_PAYMENT';

export interface TransactionResponse {
  readonly id: number;
  readonly type: TransactionType;
  readonly amount: number;
  readonly balanceAfter: number;
  readonly currency: AccountCurrency;
  readonly counterpartyIban: string | null;
  readonly description: string | null;
  readonly createdAt: string;
}

// The body of a deposit or a withdrawal
export interface MovementRequest {
  readonly amount: number;
  readonly description?: string;
}

// The body of POST /api/transfers; the Idempotency-Key goes in a header
export interface TransferRequest {
  readonly fromIban: string;
  readonly toIban: string;
  readonly amount: number;
  readonly description?: string;
}

export interface TransferResponse {
  readonly id: number;
  readonly fromIban: string;
  readonly toIban: string;
  readonly amount: number;
  readonly currency: AccountCurrency;
  readonly description: string | null;
  readonly createdAt: string;
}
