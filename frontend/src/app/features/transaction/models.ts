import { PageRequest } from '../../shared/paged';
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

export const TRANSACTION_TYPE_LABELS: Readonly<Record<TransactionType, string>> = {
  DEPOSIT: $localize`:@@movement.type.deposit:Deposit`,
  WITHDRAWAL: $localize`:@@movement.type.withdrawal:Withdrawal`,
  TRANSFER_IN: $localize`:@@movement.type.transferIn:Transfer in`,
  TRANSFER_OUT: $localize`:@@movement.type.transferOut:Transfer out`,
  CARD_PAYMENT: $localize`:@@movement.type.cardPayment:Card payment`,
  AUTOMATED_PAYMENT: $localize`:@@movement.type.automatedPayment:Automated payment`,
};

// Money that came into the account; every other type took money out of it
export function isIncoming(type: TransactionType): boolean {
  return type === 'DEPOSIT' || type === 'TRANSFER_IN';
}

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

// One page of the history of an account, with its optional filters. The description matches any part
// of the text, whatever the case
export interface HistoryQuery extends PageRequest {
  readonly iban: string;
  readonly type?: TransactionType;
  readonly description?: string;
}

// The cursor feed: the newest movements first, then the ones older than the cursor
export interface FeedQuery {
  readonly iban: string;
  readonly limit: number;
  readonly cursor?: number;
}

// nextCursor is null when there is nothing older to read
export interface TransactionFeed {
  readonly data: readonly TransactionResponse[];
  readonly nextCursor: number | null;
}
