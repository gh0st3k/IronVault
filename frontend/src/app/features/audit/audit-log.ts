import { CurrencyPipe, DatePipe } from '@angular/common';
import {
  Component,
  DOCUMENT,
  effect,
  inject,
  InjectionToken,
  linkedSignal,
  signal,
} from '@angular/core';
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
import { onPhone } from '../../shared/phone';
import { AuditApi } from './audit-api';
import { AuditEntryResponse } from './models';

// How long after an answer the first page of the log is read again
export const AUDIT_LOG_POLLING = new InjectionToken<{ delayMs: number }>('AUDIT_LOG_POLLING', {
  factory: () => ({ delayMs: 5000 }),
});

// /audit-log, for the administrator: every transfer the bank made, page by page and newest first.
// The API writes each line after its transfer commits, on another thread (@TransactionalEventListener
// and @Async), so a line is the proof that the money really moved. The first page reads itself again
// every few seconds: a transfer made in another window appears at the top without a reload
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
  // The browser says when the tab goes out of view and comes back
  host: { '(document:visibilitychange)': 'lookAgain()' },
})
export class AuditLog {
  private readonly api = inject(AuditApi);
  private readonly polling = inject(AUDIT_LOG_POLLING);
  private readonly document = inject(DOCUMENT);

  protected readonly phone = onPhone();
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

  // Whether the tab is in view. Nothing is read by itself while it is not: nobody is looking
  private readonly inView = signal(!this.document.hidden);

  constructor() {
    effect((onCleanup) => {
      // isLoading is read so the effect runs again after every answer, even one with the same lines:
      // each run sets the timer for one more read. An answer that is a problem counts too, so a
      // read that failed for a moment is made again by itself. Only the first page is kept up to
      // date, where the new lines arrive: the others are read when the administrator turns to them
      if (this.entries.isLoading() || this.pageRequest().page !== 0 || !this.inView()) {
        return;
      }
      const timer = setTimeout(() => this.entries.reload(), this.polling.delayMs);
      onCleanup(() => clearTimeout(timer));
    });
  }

  protected lookAgain(): void {
    this.inView.set(!this.document.hidden);
  }

  protected turnPage(event: PageEvent): void {
    this.pageRequest.set({ page: event.pageIndex, size: event.pageSize });
  }
}
