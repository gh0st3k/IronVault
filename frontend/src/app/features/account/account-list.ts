import { NgTemplateOutlet } from '@angular/common';
import { Component, computed, inject } from '@angular/core';
import { MatButton } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIcon } from '@angular/material/icon';
import { MatProgressBar } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { RouterLink } from '@angular/router';
import { Session } from '../../core/auth/session';
import { reloadOnTransfer } from '../../core/notifications/reload-on-transfer';
import { formatIban } from '../../shared/iban-pipe';
import { LoadError } from '../../shared/load-error';
import { TotalBalance } from '../exchange/total-balance';
import { AccountApi } from './account-api';
import { AccountTable } from './account-table';
import { AccountResponse } from './models';
import { OpenAccountData, OpenAccountDialog } from './open-account-dialog';

// /accounts for a customer: the accounts of whoever is logged in (sub in the token is the customer id)
@Component({
  selector: 'iv-account-list',
  imports: [
    AccountTable,
    LoadError,
    MatButton,
    MatIcon,
    MatProgressBar,
    NgTemplateOutlet,
    RouterLink,
    TotalBalance,
  ],
  templateUrl: './account-list.html',
  styleUrl: './account-list.scss',
})
export class AccountList {
  private readonly session = inject(Session);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);

  protected readonly customerId = computed(() => this.session.claims()?.sub);
  protected readonly accounts = inject(AccountApi).accountsOf(this.customerId);
  // The bank adds up the open accounts: with none of them there is no total to show
  protected readonly hasOpenAccount = computed(
    () =>
      this.accounts.hasValue() &&
      this.accounts.value().some((account) => account.status !== 'CLOSED'),
  );

  constructor() {
    // A transfer that reaches one of the accounts changes its balance: read the list again
    reloadOnTransfer(
      () => (this.accounts.hasValue() ? this.accounts.value().map((account) => account.iban) : []),
      () => this.accounts.reload(),
    );
  }

  protected openAccount(): void {
    const customerId = this.customerId();
    if (customerId === undefined) {
      return;
    }
    this.dialog
      .open<OpenAccountDialog, OpenAccountData, AccountResponse>(OpenAccountDialog, {
        data: { customerId },
        width: '28rem',
      })
      .afterClosed()
      .subscribe((opened) => {
        if (opened) {
          // The balances come from the API again, never from arithmetic in the browser
          this.accounts.reload();
          this.snackBar.open(
            $localize`:@@accounts.opened:Account ${formatIban(opened.iban)}:iban: is open.`,
            $localize`:@@action.dismiss:Dismiss`,
            { duration: 8000 },
          );
        }
      });
  }
}
