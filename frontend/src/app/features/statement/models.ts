// The statement record of the API (statement/dto in the backend). month is written as "2026-11".
// The figures and readyAt have no value until the statement is READY
export type StatementStatus = 'PENDING' | 'READY' | 'FAILED';

export interface StatementResponse {
  readonly id: number;
  readonly iban: string;
  readonly month: string;
  readonly status: StatementStatus;
  readonly openingBalance?: number | null;
  readonly closingBalance?: number | null;
  readonly totalIn?: number | null;
  readonly totalOut?: number | null;
  readonly movementCount?: number | null;
  readonly createdAt: string;
  readonly readyAt?: string | null;
}
