import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, inject, linkedSignal, signal } from '@angular/core';
import { MatPaginator, PageEvent } from '@angular/material/paginator';
import { MatProgressBar } from '@angular/material/progress-bar';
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
import { LoadError } from '../../shared/load-error';
import { PageRequest, Paged } from '../../shared/paged';
import { AuditApi } from './audit-api';
import { AuditEntryResponse } from './models';

// /audit-log, for the administrator: every transfer the bank made, page by page and newest first.
// The API writes each line after its transfer commits, on another thread (@TransactionalEventListener
// and @Async), so a line is the proof that the money really moved
@Component({
  selector: 'iv-audit-log',
  imports: [
    CurrencyPipe,
    DatePipe,
    IbanPipe,
    LoadError,
    MatCell,
    MatCellDef,
    MatColumnDef,
    MatHeaderCell,
    MatHeaderCellDef,
    MatHeaderRow,
    MatHeaderRowDef,
    MatPaginator,
    MatProgressBar,
    MatRow,
    MatRowDef,
    MatTable,
  ],
  templateUrl: './audit-log.html',
  styleUrl: './audit-log.scss',
})
export class AuditLog {
  private readonly api = inject(AuditApi);

  protected readonly columns = ['recorded', 'transfer', 'from', 'to', 'amount'];
  protected readonly pageSizes = [10, 20, 50];
  private readonly pageRequest = signal<PageRequest>({ page: 0, size: 20 });
  protected readonly entries = this.api.entries(this.pageRequest);
  // The page on screen. While the next one loads the resource has no value, so this keeps the last
  // page, and the paginator with the keyboard focus on it, until the new rows arrive
  protected readonly shown = linkedSignal<
    Paged<AuditEntryResponse> | undefined,
    Paged<AuditEntryResponse> | undefined
  >({
    source: () => (this.entries.hasValue() ? this.entries.value() : undefined),
    computation: (page, previous) => page ?? previous?.value,
  });

  // The table keeps the row of a line it already shows when the page is read again
  protected readonly byId = (_index: number, entry: AuditEntryResponse) => entry.id;

  protected turnPage(event: PageEvent): void {
    this.pageRequest.set({ page: event.pageIndex, size: event.pageSize });
  }
}
