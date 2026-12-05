import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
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
import { PageRequest } from '../../shared/paged';
import { AccountApi } from './account-api';
import { AccountTable } from './account-table';
import { CustomerSummary } from './models';

// /accounts for the administrator, who has no accounts of their own: the customers page by page, and
// the accounts of the one picked, read only (the API does not let an administrator move money)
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

  protected readonly selected = signal<CustomerSummary | undefined>(undefined);
  protected readonly accounts = this.api.accountsOf(
    computed(() => this.selected()?.id.toString()),
  );

  protected turnPage(event: PageEvent): void {
    this.pageRequest.set({ page: event.pageIndex, size: event.pageSize });
  }
}
