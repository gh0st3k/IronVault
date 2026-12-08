import { CurrencyPipe, DatePipe } from '@angular/common';
import {
  Component,
  computed,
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
import {
  ACCOUNT_NAMES,
  ACCOUNT_STATUS_LABELS,
  AccountResponse,
  AccountStatusRequest,
} from './models';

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

  protected readonly accountNames = ACCOUNT_NAMES;
  protected readonly statusLabels = ACCOUNT_STATUS_LABELS;
  // The detail of the API when an action on the account fails; empty when there is nothing to say.
  // The router reuses this page from one IBAN to the next, so both start again with each account
  protected readonly problem = linkedSignal({ source: this.iban, computation: () => '' });
  protected readonly closing = linkedSignal({ source: this.iban, computation: () => false });
  // True while one more read of the account is owed: see readAgain
  private readonly readOwed = linkedSignal({ source: this.iban, computation: () => false });
  // True while a freeze or an unfreeze is on its way
  protected readonly changingStatus = linkedSignal({ source: this.iban, computation: () => false });
  // The button that freezes and unfreezes waits while its own request, a close or a read of the
  // account is on its way: until the page shows the account as it is now
  protected readonly statusWaits = computed(
    () => this.changingStatus() || this.closing() || this.account.isLoading(),
  );
  // True while the question about freezing is open, so a second press does not ask again
  private askingToFreeze = false;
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
        data: { iban: account.iban, currency: account.currency, kind, balance: account.balance },
        width: '28rem',
      })
      .afterClosed()
      .subscribe((movement) => {
        if (movement) {
          // The page reads the account and its activity again; the snack bar quotes the balance the API computed
          this.readAgain();
          this.activity()?.refresh();
          const balance = formatMoney(movement.balanceAfter, movement.currency, this.locale);
          const done =
            kind === 'deposit'
              ? $localize`:@@account.deposited:Deposit done. New balance: ${balance}:balance:.`
              : $localize`:@@account.withdrawn:Withdrawal done. New balance: ${balance}:balance:.`;
          this.snackBar.open(done, $localize`:@@action.dismiss:Dismiss`, { duration: 8000 });
        }
      });
  }

  protected askToClose(account: AccountResponse): void {
    this.dialog
      .open<ConfirmDialog, ConfirmData, boolean>(ConfirmDialog, {
        data: {
          title: $localize`:@@account.close.title:Close this account?`,
          message: $localize`:@@account.close.message:${formatIban(account.iban)}:iban: will be closed for good and its cards cancelled. Only an account with a zero balance can be closed.`,
          confirm: $localize`:@@account.close:Close account`,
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

  // For the administrator: the one button that freezes an active account and unfreezes a frozen one.
  // It keeps the keyboard focus while it waits, so the browser does not see it as disabled and still
  // delivers its clicks: the wait is checked here
  protected pressStatus(account: AccountResponse): void {
    if (this.statusWaits()) {
      return;
    }
    if (account.status === 'ACTIVE') {
      this.askToFreeze(account);
    } else {
      void this.changeStatus(account, 'ACTIVE');
    }
  }

  // A key held down presses the focused button again and again. This button keeps the focus when
  // the question closes, so the Enter that confirmed a freeze would go on to undo it: only a new
  // press counts
  protected ignoreHeldEnter(event: KeyboardEvent): void {
    if (event.key === 'Enter' && event.repeat) {
      event.preventDefault();
    }
  }

  // Freezing asks first: the owner loses the use of the account at once. Making it active again
  // gives that back, so it does not ask
  private askToFreeze(account: AccountResponse): void {
    if (this.askingToFreeze) {
      return;
    }
    this.askingToFreeze = true;
    this.dialog
      .open<ConfirmDialog, ConfirmData, boolean>(ConfirmDialog, {
        data: {
          title: $localize`:@@account.freeze.title:Freeze this account?`,
          message: $localize`:@@account.freeze.message:${formatIban(account.iban)}:iban: will refuse deposits, withdrawals, transfers in and out, and new cards until it is unfrozen. Its balance stays as it is.`,
          confirm: $localize`:@@account.freeze:Freeze account`,
        },
        width: '28rem',
      })
      .afterClosed()
      .subscribe((confirmed) => {
        this.askingToFreeze = false;
        if (confirmed) {
          void this.changeStatus(account, 'FROZEN');
        }
      });
  }

  // As with closing, the answer may come after the page has moved on to another account or is gone:
  // then only the snack bar reports it, a refusal too
  private async changeStatus(
    account: AccountResponse,
    status: AccountStatusRequest['status'],
  ): Promise<void> {
    const stillShown = () => !this.gone && this.iban() === account.iban;
    const iban = formatIban(account.iban);
    this.problem.set('');
    this.changingStatus.set(true);
    try {
      await this.api.changeStatus(account.iban, status);
      const done =
        status === 'FROZEN'
          ? $localize`:@@account.frozen:Account ${iban}:iban: is frozen.`
          : $localize`:@@account.unfrozen:Account ${iban}:iban: is active again.`;
      this.snackBar.open(done, $localize`:@@action.dismiss:Dismiss`, { duration: 8000 });
    } catch (error) {
      if (stillShown()) {
        this.problem.set(problemMessage(error));
      } else {
        const failed =
          status === 'FROZEN'
            ? $localize`:@@account.notFrozen:Account ${iban}:iban: was not frozen.`
            : $localize`:@@account.notUnfrozen:Account ${iban}:iban: was not unfrozen.`;
        this.snackBar.open(
          `${failed} ${problemMessage(error)}`,
          $localize`:@@action.dismiss:Dismiss`,
          { duration: 8000 },
        );
      }
    } finally {
      if (stillShown()) {
        this.changingStatus.set(false);
        // Read again whether or not it worked: a refusal means the account is not as the page shows it
        this.readAgain();
      }
    }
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
      this.snackBar.open(
        $localize`:@@account.closed:Account ${formatIban(account.iban)}:iban: is closed.`,
        $localize`:@@action.dismiss:Dismiss`,
        { duration: 8000 },
      );
      if (stillShown()) {
        await this.router.navigateByUrl('/accounts');
      }
    } catch (error) {
      if (stillShown()) {
        this.problem.set(problemMessage(error));
      } else {
        const failed = $localize`:@@account.notClosed:Account ${formatIban(account.iban)}:iban: was not closed.`;
        this.snackBar.open(
          `${failed} ${problemMessage(error)}`,
          $localize`:@@action.dismiss:Dismiss`,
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
