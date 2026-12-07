import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, computed, inject, input, linkedSignal, signal } from '@angular/core';
import { MatButtonToggle, MatButtonToggleGroup } from '@angular/material/button-toggle';
import { MatProgressBar } from '@angular/material/progress-bar';
import { LoadError } from '../../shared/load-error';
import { ACCOUNT_CURRENCIES, AccountCurrency, AccountResponse } from '../account/models';
import { ExchangeApi } from './exchange-api';
import { TotalBalanceResponse } from './models';

// Everything a customer holds, in the currency they choose, for the top of their accounts. The bank
// converts and adds up (GET /api/customers/{id}/total-balance); the browser only shows its answer
@Component({
  selector: 'iv-total-balance',
  imports: [
    CurrencyPipe,
    DatePipe,
    LoadError,
    MatButtonToggle,
    MatButtonToggleGroup,
    MatProgressBar,
  ],
  templateUrl: './total-balance.html',
  styleUrl: './total-balance.scss',
})
export class TotalBalance {
  readonly customerId = input.required<string | undefined>();
  // The accounts the page shows. Nothing here adds them up: a new list only says that the balances
  // may have changed, so the bank is asked for the total again
  readonly accounts = input.required<readonly AccountResponse[]>();

  protected readonly currencies = ACCOUNT_CURRENCIES;
  protected readonly currency = signal<AccountCurrency>('EUR');
  protected readonly total = inject(ExchangeApi).totalBalance(() => {
    // Read only to depend on it: the request is made again whenever the page hands over the accounts
    // again. A request still on its way is dropped then, so an older answer never overwrites a newer
    this.accounts();
    return this.customerId();
  }, this.currency);

  // A new request empties the resource until its answer arrives: the last total stays on screen
  // meanwhile, always written in its own currency. Not after a problem, and not for another
  // customer: then the next total starts from an empty panel, with its bar.
  // A linkedSignal is worked out when it is read, not when its source changes. The template reads
  // this one first on every render, so it sees each state that was on screen, a problem included
  protected readonly shown = linkedSignal<
    { customerId: string | undefined; total: TotalBalanceResponse | undefined; failed: boolean },
    TotalBalanceResponse | undefined
  >({
    source: () => ({
      customerId: this.customerId(),
      total: this.total.hasValue() ? this.total.value() : undefined,
      failed: this.total.error() !== undefined,
    }),
    computation: (now, previous) => {
      if (now.total !== undefined) {
        return now.total;
      }
      const sameCustomer = previous?.source.customerId === now.customerId;
      return now.failed || !sameCustomer ? undefined : previous?.value;
    },
  });

  // The bar is for a total that is not on screen yet: the first one, another currency, a new try
  // after a problem. When the same total is read again after a transfer, the number changes in place
  protected readonly waiting = computed(
    () => this.total.isLoading() && this.shown()?.currency !== this.currency(),
  );
}
