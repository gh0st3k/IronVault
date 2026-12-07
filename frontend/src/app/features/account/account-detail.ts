import { CurrencyPipe, DatePipe } from '@angular/common';
import {
  Component,
  DestroyRef,
  effect,
  inject,
  linkedSignal,
  LOCALE_ID,
  viewChild,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatButton } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIcon } from '@angular/material/icon';
import { MatProgressBar } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { map } from 'rxjs';
import { Session } from '../../core/auth/session';
import { reloadOnTransfer } from '../../core/notifications/reload-on-transfer';
import { problemMessage } from '../../core/problem-detail';
import { ConfirmData, ConfirmDialog } from '../../shared/confirm-dialog';
import { compactIban, formatIban, IbanPipe } from '../../shared/iban-pipe';
import { LoadError } from '../../shared/load-error';
import { formatMoney } from '../../shared/money';
import { AccountCards } from '../card/account-cards';
import { AccountStandingOrders } from '../standing-order/account-standing-orders';
import { AccountStatement } from '../statement/account-statement';
import { TransactionResponse } from '../transaction/models';
import { MovementData, MovementDialog } from '../transaction/movement-dialog';
import { RecentActivity } from '../transaction/recent-activity';
import { AccountApi } from './account-api';
import { ACCOUNT_STATUS_LABELS, ACCOUNT_TYPE_LABELS, AccountResponse } from './models';

// /accounts/:iban: one account, with what it holds and what can be done with it
@Component({
  selector: 'iv-account-detail',
  imports: [
    AccountCards,
    AccountStandingOrders,
    AccountStatement,
    CurrencyPipe,
    DatePipe,
    IbanPipe,
    LoadError,
    MatButton,
    MatIcon,
    MatProgressBar,
    RecentActivity,
    RouterLink,
  ],
  templateUrl: './account-detail.html',
  styleUrl: './account-detail.scss',
})
export class AccountDetail {
  private readonly api = inject(AccountApi);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);
  private readonly router = inject(Router);
  private readonly locale = inject(LOCALE_ID);

  // The API accepts an IBAN in lowercase or with spaces, so an address may carry one. The page keeps
  // it in the one form the API answers with: the page compares it with the IBANs of accounts and
  // transfers, and those would never match the text of such an address
  protected readonly iban = toSignal(
    inject(ActivatedRoute).paramMap.pipe(
      map((params) => {
        const iban = params.get('iban');
        return iban === null ? undefined : compactIban(iban);
      }),
    ),
  );
  protected readonly account = this.api.account(this.iban);
  protected readonly isAdmin = inject(Session).isAdmin;
  private readonly activity = viewChild(RecentActivity);

  protected readonly typeLabels = ACCOUNT_TYPE_LABELS;
  protected readonly statusLabels = ACCOUNT_STATUS_LABELS;
  // The detail of the API when an action on the account fails; empty when there is nothing to say.
  // The router reuses this page from one IBAN to the next, so both start again with each account
  protected readonly problem = linkedSignal({ source: this.iban, computation: () => '' });
  protected readonly closing = linkedSignal({ source: this.iban, computation: () => false });
  // True while one more read of the account is owed: see readAgain
  private readonly readOwed = linkedSignal({ source: this.iban, computation: () => false });
  // True once the user has left for another page and this one is gone: see close
  private gone = false;

  constructor() {
    inject(DestroyRef).onDestroy(() => (this.gone = true));
    // A transfer on this account changes its balance and adds a movement: read both again
    reloadOnTransfer(
      () => {
        const iban = this.iban();
        return iban === undefined ? [] : [iban];
      },
      () => {
        this.readAgain();
        this.activity()?.refresh();
      },
    );
    effect(() => {
      if (this.readOwed() && !this.account.isLoading()) {
        this.readOwed.set(false);
        this.account.reload();
      }
    });
  }

  // Reads the account again after something changed it. reload() does nothing while a read is
  // already on its way, and that read may have left before the change: then one more follows as soon
  // as it lands
  protected readAgain(): void {
    if (!this.account.reload()) {
      this.readOwed.set(true);
    }
  }

  protected move(account: AccountResponse, kind: MovementData['kind']): void {
    this.dialog
      .open<MovementDialog, MovementData, TransactionResponse>(MovementDialog, {
        data: { iban: account.iban, currency: account.currency, kind },
        width: '28rem',
      })
      .afterClosed()
      .subscribe((movement) => {
        if (movement) {
          // The page reads the account and its activity again; the snack bar quotes the balance the API computed
          this.readAgain();
          this.activity()?.refresh();
          const balance = formatMoney(movement.balanceAfter, movement.currency, this.locale);
          const done = kind === 'deposit' ? 'Deposit done' : 'Withdrawal done';
          this.snackBar.open(`${done}. New balance: ${balance}.`, 'Dismiss', { duration: 8000 });
        }
      });
  }

  protected askToClose(account: AccountResponse): void {
    this.dialog
      .open<ConfirmDialog, ConfirmData, boolean>(ConfirmDialog, {
        data: {
          title: 'Close this account?',
          message: `${formatIban(account.iban)} will be closed for good and its cards cancelled. Only an account with a zero balance can be closed.`,
          confirm: 'Close account',
        },
        width: '28rem',
      })
      .afterClosed()
      .subscribe((confirmed) => {
        if (confirmed) {
          void this.close(account);
        }
      });
  }

  // The answer may come after the page has moved on to another account, or after the user has left
  // it altogether. Then only the snack bar reports it, a refusal too; the problem, the busy button
  // and the way back to the list belong to the account on the page, if there still is one. The IBAN
  // alone does not tell: a page that is gone keeps the last one it showed
  private async close(account: AccountResponse): Promise<void> {
    const stillShown = () => !this.gone && this.iban() === account.iban;
    this.problem.set('');
    this.closing.set(true);
    try {
      await this.api.close(account.iban);
      this.snackBar.open(`Account ${formatIban(account.iban)} is closed.`, 'Dismiss', {
        duration: 8000,
      });
      if (stillShown()) {
        await this.router.navigateByUrl('/accounts');
      }
    } catch (error) {
      if (stillShown()) {
        this.problem.set(problemMessage(error));
      } else {
        this.snackBar.open(
          `Account ${formatIban(account.iban)} was not closed. ${problemMessage(error)}`,
          'Dismiss',
          { duration: 8000 },
        );
      }
    } finally {
      if (stillShown()) {
        this.closing.set(false);
      }
    }
  }
}
