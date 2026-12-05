import { CurrencyPipe } from '@angular/common';
import { Component, computed, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { IbanPipe } from '../../shared/iban-pipe';
import { ACCOUNT_STATUS_LABELS, ACCOUNT_TYPE_LABELS, AccountResponse } from './models';

// A list of accounts: each row says what the account is and, on the right, what it holds. Closed
// accounts go last and dimmed, since nothing can happen on them any more. With linked, each row opens
// the account's page; the administrator's read-only view turns that off
@Component({
  selector: 'iv-account-table',
  imports: [CurrencyPipe, IbanPipe, RouterLink],
  templateUrl: './account-table.html',
  styleUrl: './account-table.scss',
})
export class AccountTable {
  readonly accounts = input.required<readonly AccountResponse[]>();
  readonly linked = input(true);

  protected readonly typeLabels = ACCOUNT_TYPE_LABELS;
  protected readonly statusLabels = ACCOUNT_STATUS_LABELS;

  // The API answers in the order the accounts were opened; only the closed ones move to the end
  protected readonly ordered = computed(() => [
    ...this.accounts().filter((account) => account.status !== 'CLOSED'),
    ...this.accounts().filter((account) => account.status === 'CLOSED'),
  ]);
}
