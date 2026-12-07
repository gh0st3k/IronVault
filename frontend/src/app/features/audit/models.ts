import { AccountCurrency } from '../account/models';

// One line of the audit log, field by field as the API's AuditEntryResponse: a transfer that
// committed, when it did, and when the log wrote it down. Dates arrive as ISO strings
export interface AuditEntryResponse {
  readonly id: number;
  readonly transferId: number;
  readonly fromIban: string;
  readonly toIban: string;
  readonly amount: number;
  readonly currency: AccountCurrency;
  readonly completedAt: string;
  readonly recordedAt: string;
}
