import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, input } from '@angular/core';
import {
  MatCell,
  MatCellDef,
  MatColumnDef,
  MatHeaderCell,
  MatHeaderCellDef,
  MatHeaderRow,
  MatHeaderRowDef,
  MatRow,
  MatRowDef,
  MatTable,
} from '@angular/material/table';
import { IbanPipe } from '../../shared/iban-pipe';
import { onPhone } from '../../shared/phone';
import {
  isIncoming,
  TRANSACTION_TYPE_LABELS,
  TransactionResponse,
  TransactionType,
} from './models';

// The movements of one account as a table, newest first as the API sends them. The API's amounts are
// always positive, so the sign comes from the type: money in is green with a plus, the rest has a minus
@Component({
  selector: 'iv-movement-table',
  imports: [
    CurrencyPipe,
    DatePipe,
    IbanPipe,
    MatCell,
    MatCellDef,
    MatColumnDef,
    MatHeaderCell,
    MatHeaderCellDef,
    MatHeaderRow,
    MatHeaderRowDef,
    MatRow,
    MatRowDef,
    MatTable,
  ],
  templateUrl: './movement-table.html',
  styleUrl: './movement-table.scss',
})
export class MovementTable {
  readonly movements = input.required<readonly TransactionResponse[]>();

  protected readonly phone = onPhone();
  protected readonly columns = ['date', 'description', 'counterparty', 'amount', 'balance'];
  protected readonly isIncoming = isIncoming;
  protected label(type: TransactionType): string {
    return TRANSACTION_TYPE_LABELS[type];
  }

  protected readonly trackById = (_: number, movement: TransactionResponse) => movement.id;
}
