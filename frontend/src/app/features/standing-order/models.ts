// The standing order records of the API (standingorder/dto in the backend). Dates without a time, such
// as nextRunOn, are written as "2026-12-07"; the day they name is counted in UTC, like the bank does
export type RunStatus = 'PAID' | 'FAILED';

export interface StandingOrderRequest {
  readonly toIban: string;
  readonly amount: number;
  readonly description?: string;
  // 1 to 28, so every month has that day
  readonly dayOfMonth: number;
}

export interface StandingOrderResponse {
  readonly id: number;
  readonly fromIban: string;
  readonly toIban: string;
  readonly amount: number;
  readonly description?: string | null;
  readonly dayOfMonth: number;
  readonly nextRunOn: string;
  // Both without a value until the bank has tried the first payment
  readonly lastRunOn?: string | null;
  readonly lastStatus?: RunStatus | null;
  readonly cancelledAt?: string | null;
  readonly createdAt: string;
}

export const RUN_STATUS_LABELS: Record<RunStatus, string> = {
  PAID: $localize`:@@orders.status.paid:Paid`,
  FAILED: $localize`:@@orders.status.failed:Not paid`,
};
