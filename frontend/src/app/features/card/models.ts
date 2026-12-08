import { AccountCurrency } from '../account/models';

// The card records of the API, field by field (card/dto in the backend). The full number and the CVV
// never leave the server: the card comes with its last four digits only

export type CardType = 'DEBIT';
export type CardStatus = 'ACTIVE' | 'BLOCKED' | 'CANCELLED';

export interface CardResponse {
  readonly id: number;
  // "**** **** **** 5678"
  readonly maskedNumber: string;
  // Month and year as printed on the card, "12/30"
  readonly expiry: string;
  readonly type: CardType;
  readonly status: CardStatus;
  // In the currency of the account
  readonly dailyLimit: number;
  readonly accountIban: string;
}

// GET /api/cards/{id}/daily-limit: what the card paid since the start of today (UTC) and what is left.
// The server computes it: the browser never subtracts
export interface DailyLimitResponse {
  readonly cardId: number;
  readonly dailyLimit: number;
  readonly paidToday: number;
  // 0 when the limit was lowered under what was paid
  readonly left: number;
  readonly currency: AccountCurrency;
  // ISO date the numbers are for, in UTC
  readonly day: string;
}

// The body of PUT /api/cards/{id}/status
export interface CardStatusRequest {
  readonly status: CardStatus;
}

export const CARD_TYPE_LABELS: Readonly<Record<CardType, string>> = {
  DEBIT: $localize`:@@card.type.debit:Debit card`,
};

export const CARD_STATUS_LABELS: Readonly<Record<CardStatus, string>> = {
  ACTIVE: $localize`:@@card.status.active:Active`,
  BLOCKED: $localize`:@@card.status.blocked:Blocked`,
  CANCELLED: $localize`:@@card.status.cancelled:Cancelled`,
};

// The number as the screens print it: dots instead of the asterisks of the API
export function displayNumber(maskedNumber: string): string {
  return maskedNumber.replace(/\*/g, '•');
}

// The last four digits, for the name a screen reader gives the card
export function lastFour(maskedNumber: string): string {
  return maskedNumber.slice(-4);
}

// What a screen reader calls the link and the buttons of one card: the last four digits tell the cards
// apart
export const CARD_ACTION_LABELS = {
  open: (card: CardResponse) =>
    $localize`:@@card.action.open:Open card ending ${lastFour(card.maskedNumber)}:last4:`,
  block: (card: CardResponse) =>
    $localize`:@@card.action.block:Block card ending ${lastFour(card.maskedNumber)}:last4:`,
  unblock: (card: CardResponse) =>
    $localize`:@@card.action.unblock:Unblock card ending ${lastFour(card.maskedNumber)}:last4:`,
  cancel: (card: CardResponse) =>
    $localize`:@@card.action.cancel:Cancel card ending ${lastFour(card.maskedNumber)}:last4:`,
};

// The snack bar after a card changes state: one whole sentence for each state
export function cardChanged(card: CardResponse, status: CardStatus): string {
  const last4 = lastFour(card.maskedNumber);
  switch (status) {
    case 'ACTIVE':
      return $localize`:@@card.changed.active:Card ending ${last4}:last4: is active.`;
    case 'BLOCKED':
      return $localize`:@@card.changed.blocked:Card ending ${last4}:last4: is blocked.`;
    case 'CANCELLED':
      return $localize`:@@card.changed.cancelled:Card ending ${last4}:last4: is cancelled.`;
  }
}
