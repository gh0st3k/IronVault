import { CurrencyPipe, DatePipe, formatDate } from '@angular/common';
import {
  afterRenderEffect,
  Component,
  computed,
  DestroyRef,
  ElementRef,
  inject,
  InjectionToken,
  input,
  linkedSignal,
  LOCALE_ID,
  signal,
  viewChild,
} from '@angular/core';
import { MatButton } from '@angular/material/button';
import { MatOption } from '@angular/material/core';
import { MatFormField, MatLabel } from '@angular/material/form-field';
import { MatIcon } from '@angular/material/icon';
import { MatProgressBar } from '@angular/material/progress-bar';
import { MatSelect } from '@angular/material/select';
import { problemMessage } from '../../core/problem-detail';
import { AccountResponse } from '../account/models';
import { StatementResponse } from './models';
import { StatementApi } from './statement-api';

export interface MonthOption {
  readonly value: string;
  readonly label: string;
}

// The month so far and the eleven before it, newest first, as the API writes them ("2026-11"). Counted
// in UTC, like the bank: it refuses a month that has not started there, and around midnight on the first
// day the browser's own month can be another one
export function recentMonths(today: Date, locale: string): MonthOption[] {
  // Month and year as each language writes them: "December 2026", "diciembre de 2026"
  const pattern = $localize`:@@statement.monthPattern:MMMM y`;
  return Array.from({ length: 12 }, (_, back) => {
    const first = new Date(Date.UTC(today.getUTCFullYear(), today.getUTCMonth() - back, 1));
    const value = `${first.getUTCFullYear()}-${String(first.getUTCMonth() + 1).padStart(2, '0')}`;
    const written = formatDate(first, pattern, locale, 'UTC');
    // Spanish and Galician write months in lower case; at the start of a line it takes a capital
    const label = written.charAt(0).toLocaleUpperCase(locale) + written.slice(1);
    return {
      value,
      label: back === 0 ? $localize`:@@statement.soFar:${label}:month:, so far` : label,
    };
  });
}

// How often the page reads a pending statement again, and for how long, before it stops and offers
// to check again. The bank usually needs a second or two
export const STATEMENT_POLLING = new InjectionToken<{ delayMs: number; maxReads: number }>(
  'STATEMENT_POLLING',
  { factory: () => ({ delayMs: 1000, maxReads: 20 }) },
);

// The monthly statement section of the account page. Asking for one answers at once with the
// statement still PENDING: the bank builds it in the background (@Async), and the page reads it again
// until it is READY. The figures are the bank's; the page computes none of them
@Component({
  selector: 'iv-account-statement',
  imports: [
    CurrencyPipe,
    DatePipe,
    MatButton,
    MatFormField,
    MatIcon,
    MatLabel,
    MatOption,
    MatProgressBar,
    MatSelect,
  ],
  templateUrl: './account-statement.html',
  styleUrl: './account-statement.scss',
})
export class AccountStatement {
  readonly account = input.required<AccountResponse>();

  private readonly api = inject(StatementApi);
  private readonly polling = inject(STATEMENT_POLLING);
  private destroyed = false;

  protected readonly months = recentMonths(new Date(), inject(LOCALE_ID));
  // Last month by default: the month so far is still growing
  protected readonly month = signal(this.months[1].value);
  private readonly iban = computed(() => this.account().iban);
  // The page is reused from one account to the next, so the statement and the problem start again
  protected readonly statement = linkedSignal<string, StatementResponse | undefined>({
    source: this.iban,
    computation: () => undefined,
  });
  protected readonly problem = linkedSignal({ source: this.iban, computation: () => '' });
  // The request the page is waiting for, if any. It belongs to one account, so another account starts
  // with none. A newer request replaces it, and the older one then stops reading and leaves the page alone
  private readonly waitingFor = linkedSignal<string, object | undefined>({
    source: this.iban,
    computation: () => undefined,
  });
  protected readonly busy = computed(() => this.waitingFor() !== undefined);

  private readonly result = viewChild.required<ElementRef<HTMLElement>>('result');
  private readonly status = computed(() => this.statement()?.status);

  constructor() {
    inject(DestroyRef).onDestroy(() => (this.destroyed = true));
    // The section is the last of the page, so what it shows would appear below the screen. When the
    // statement appears, and again when it is ready, the page scrolls just enough to show all of it.
    // After the render, because only then is the statement on the page; "read" is the phase that
    // runs once every change to the page is done
    afterRenderEffect({
      read: () => {
        if (this.status()) {
          this.result().nativeElement.scrollIntoView({ block: 'nearest' });
        }
      },
    });
  }

  protected monthLabel(value: string): string {
    return this.months.find((option) => option.value === value)?.label ?? value;
  }

  protected async ask(): Promise<void> {
    const iban = this.iban();
    this.problem.set('');
    this.statement.set(undefined);
    await this.whileBusy(async (request) => {
      const asked = await this.api.request(iban, this.month());
      if (this.waitingFor() === request) {
        this.statement.set(asked);
        await this.follow(asked, request);
      }
    });
  }

  protected async checkAgain(statement: StatementResponse): Promise<void> {
    this.problem.set('');
    await this.whileBusy((request) => this.follow(statement, request));
  }

  private async whileBusy(work: (request: object) => Promise<void>): Promise<void> {
    const request = {};
    this.waitingFor.set(request);
    try {
      await work(request);
    } catch (error) {
      if (this.waitingFor() === request) {
        this.problem.set(problemMessage(error));
      }
    } finally {
      if (this.waitingFor() === request) {
        this.waitingFor.set(undefined);
      }
    }
  }

  // Reads the statement again until the bank has finished it, at most maxReads times. It stops when
  // the page is gone, shows another account or waits for a newer request
  private async follow(statement: StatementResponse, request: object): Promise<void> {
    let current = statement;
    for (let reads = 0; current.status === 'PENDING' && reads < this.polling.maxReads; reads++) {
      await new Promise((resolve) => setTimeout(resolve, this.polling.delayMs));
      if (this.destroyed || this.waitingFor() !== request) {
        return;
      }
      current = await this.api.get(current.id);
      if (this.waitingFor() !== request) {
        return;
      }
      this.statement.set(current);
    }
  }
}
