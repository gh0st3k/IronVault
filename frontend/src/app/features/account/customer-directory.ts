import { DatePipe } from '@angular/common';
import { Component, computed, inject, linkedSignal, signal } from '@angular/core';
import { MatButton } from '@angular/material/button';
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
import { LoadError } from '../../shared/load-error';
import { PageRequest, Paged } from '../../shared/paged';
import { AccountApi } from './account-api';
import { AccountTable } from './account-table';
import { CustomerSummary } from './models';

// /accounts for the administrator, who has no accounts of their own: the customers page by page, and
// the accounts of the one picked. Each leads to its page, where the administrator manages the account
// but moves no money: the API does not let an administrator do that
@Component({
  selector: 'iv-customer-directory',
  imports: [
    AccountTable,
    DatePipe,
    LoadError,
    MatButton,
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
  templateUrl: './customer-directory.html',
  styleUrl: './customer-directory.scss',
})
export class CustomerDirectory {
  private readonly api = inject(AccountApi);

  protected readonly columns = ['id', 'name', 'status', 'actions'];
  protected readonly pageSizes = [10, 20, 50];
  private readonly pageRequest = signal<PageRequest>({ page: 0, size: 10 });
  protected readonly customers = this.api.customers(this.pageRequest);
  // The page on screen. While the next one loads the resource has no value, so this keeps the last
  // page, and the paginator with the keyboard focus on it, until the new rows arrive
  protected readonly shown = linkedSignal<
    Paged<CustomerSummary> | undefined,
    Paged<CustomerSummary> | undefined
  >({
    source: () => (this.customers.hasValue() ? this.customers.value() : undefined),
    computation: (page, previous) => page ?? previous?.value,
  });

  protected readonly selected = signal<CustomerSummary | undefined>(undefined);
  protected readonly accounts = this.api.accountsOf(
    computed(() => this.selected()?.id.toString()),
  );

  protected turnPage(event: PageEvent): void {
    this.pageRequest.set({ page: event.pageIndex, size: event.pageSize });
  }
}
