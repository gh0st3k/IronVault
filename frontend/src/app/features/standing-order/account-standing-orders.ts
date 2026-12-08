import { CurrencyPipe, DatePipe } from '@angular/common';
import {
  Component,
  computed,
  effect,
  inject,
  InjectionToken,
  input,
  LOCALE_ID,
  output,
  signal,
  untracked,
} from '@angular/core';
import { MatButton } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIcon } from '@angular/material/icon';
import { MatProgressBar } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Session } from '../../core/auth/session';
import { problemMessage } from '../../core/problem-detail';
import { ConfirmData, ConfirmDialog } from '../../shared/confirm-dialog';
import { formatIban, IbanPipe } from '../../shared/iban-pipe';
import { LoadError } from '../../shared/load-error';
import { formatMoney } from '../../shared/money';
import { AccountResponse } from '../account/models';
import { RUN_STATUS_LABELS, StandingOrderResponse } from './models';
import { StandingOrderApi } from './standing-order-api';
import { StandingOrderData, StandingOrderDialog } from './standing-order-dialog';
import { TODAY, utcDate } from './today';

// How often the section reads the orders again while one of them waits for today's payment, and how
// many times before it stops. The bank's job runs every minute
export const STANDING_ORDER_POLLING = new InjectionToken<{ delayMs: number; maxReads: number }>(
  'STANDING_ORDER_POLLING',
  { factory: () => ({ delayMs: 5000, maxReads: 24 }) },
);

// The standing orders section of the account page: the payments the bank makes from this account on
// its own every month (@Scheduled in the API). The owner sets them up and cancels them; nobody asks
// for a payment. When the day of an order has come the section reads the list again until the bank
// has paid it, so the result appears without touching the page
@Component({
  selector: 'iv-account-standing-orders',
  imports: [CurrencyPipe, DatePipe, IbanPipe, LoadError, MatButton, MatIcon, MatProgressBar],
  templateUrl: './account-standing-orders.html',
  styleUrl: './account-standing-orders.scss',
})
export class AccountStandingOrders {
  readonly account = input.required<AccountResponse>();
  // An order that was due is no longer: the bank paid it or could not, or it was cancelled. The
  // page reads the account again for its balance and its movements, also when no notification
  // tells it to (the administrator gets none)
  readonly settled = output<void>();

  private readonly api = inject(StandingOrderApi);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);
  private readonly locale = inject(LOCALE_ID);
  private readonly polling = inject(STANDING_ORDER_POLLING);
  private readonly today = inject(TODAY);
  // Only the owner sets up payments from an account, as only the owner moves its money
  protected readonly isAdmin = inject(Session).isAdmin;

  // The page reads the account again after every transfer and hands over a new object each time.
  // Its IBAN is the same text, so the orders are not read again for that, and the list stays in place
  private readonly iban = computed(() => this.account().iban);
  protected readonly orders = this.api.ordersOf(this.iban);
  // The detail of the API when an action fails
  protected readonly problem = signal('');
  // The order whose cancellation is on its way: every Cancel button waits for the answer
  protected readonly busyId = signal<number | undefined>(undefined);
  // True while the section reads the list again by itself, waiting for the bank to pay
  protected readonly waiting = signal(false);
  protected readonly statusLabels = RUN_STATUS_LABELS;

  // How many times the list was read again by itself since the last order was set up
  private reads = 0;
  // A read asked for while another was on its way: it is made as soon as that one ends
  private readAgain = false;
  // Some order was due in the last answer
  private wasDue = false;

  constructor() {
    effect((onCleanup) => {
      // isLoading is read so the effect runs again after every answer, even one with the same
      // orders: each run sets the timer for one more read
      if (this.orders.isLoading()) {
        return;
      }
      if (this.readAgain) {
        this.readAgain = false;
        this.orders.reload();
        return;
      }
      const due =
        this.orders.hasValue() && this.orders.value().some((order) => this.isDue(order));
      if (this.wasDue && !due && this.orders.hasValue()) {
        // untracked: what the page does with the news is not a reason for this effect to run again
        untracked(() => this.settled.emit());
      }
      this.wasDue = due;
      if (!due || this.reads >= this.polling.maxReads) {
        // Nothing to wait for, a read failed, or the bank took too long and the section gave up
        this.waiting.set(false);
        return;
      }
      this.waiting.set(true);
      const timer = setTimeout(() => {
        this.reads++;
        this.orders.reload();
      }, this.polling.delayMs);
      onCleanup(() => clearTimeout(timer));
    });
  }

  // Reads the list now, after a change. While another read is on its way the resource takes no
  // second one, and that one may have left before the change: then the list is read again when
  // it ends, or the change would not show
  private readNow(): void {
    if (!this.orders.reload()) {
      this.readAgain = true;
    }
  }

  // The day of the order has come and the bank has not paid it yet. The dates are text such as
  // "2026-12-07", which compares in the order of the calendar
  protected isDue(order: StandingOrderResponse): boolean {
    return order.nextRunOn <= utcDate(this.today());
  }

  // A double click must not stack a second dialog
  private asking = false;

  protected setUp(): void {
    if (this.asking) {
      return;
    }
    this.asking = true;
    const { iban, currency } = this.account();
    this.dialog
      .open<StandingOrderDialog, StandingOrderData, StandingOrderResponse>(StandingOrderDialog, {
        data: { iban, currency },
        width: '28rem',
      })
      .afterClosed()
      .subscribe((order) => {
        this.asking = false;
        if (order) {
          this.reads = 0;
          this.readNow();
          const done = this.isDue(order)
            ? $localize`:@@orders.setUp.dueToday:Standing order set up. The bank makes the first payment within a minute.`
            : $localize`:@@orders.setUp:Standing order set up. The bank pays it on its day.`;
          this.snackBar.open(done, $localize`:@@action.dismiss:Dismiss`, { duration: 8000 });
        }
      });
  }

  // What a screen reader calls the cancel button of an order: its amount and account tell them apart
  protected cancelLabel(order: StandingOrderResponse): string {
    const amount = formatMoney(order.amount, this.account().currency, this.locale);
    return $localize`:@@orders.cancelLabel:Cancel order of ${amount}:amount: to ${formatIban(order.toIban)}:iban:`;
  }

  protected askToCancel(order: StandingOrderResponse): void {
    if (this.asking) {
      return;
    }
    this.asking = true;
    const amount = formatMoney(order.amount, this.account().currency, this.locale);
    this.dialog
      .open<ConfirmDialog, ConfirmData, boolean>(ConfirmDialog, {
        data: {
          title: $localize`:@@orders.cancel.title:Cancel this standing order?`,
          message: $localize`:@@orders.cancel.message:The bank stops paying ${amount}:amount: to ${formatIban(order.toIban)}:iban: every month. The payments already made stay as they are.`,
          confirm: $localize`:@@orders.cancel:Cancel order`,
          dismiss: $localize`:@@orders.keep:Keep order`,
        },
        width: '28rem',
      })
      .afterClosed()
      .subscribe((confirmed) => {
        this.asking = false;
        if (confirmed) {
          void this.cancel(order);
        }
      });
  }

  private async cancel(order: StandingOrderResponse): Promise<void> {
    if (this.busyId() !== undefined) {
      return;
    }
    this.problem.set('');
    this.busyId.set(order.id);
    try {
      await this.api.cancel(order.id);
      this.snackBar.open(
        $localize`:@@orders.cancelled:Standing order cancelled.`,
        $localize`:@@action.dismiss:Dismiss`,
        { duration: 8000 },
      );
    } catch (error) {
      this.problem.set(problemMessage(error));
    } finally {
      this.busyId.set(undefined);
      // The order may be gone whether or not the request worked
      this.readNow();
    }
  }
}
