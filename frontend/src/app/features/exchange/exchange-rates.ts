import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { MatButton } from '@angular/material/button';
import { MatButtonToggle, MatButtonToggleGroup } from '@angular/material/button-toggle';
import { MatProgressBar } from '@angular/material/progress-bar';
import { LoadError } from '../../shared/load-error';
import { ACCOUNT_CURRENCIES, ACCOUNT_CURRENCY_LABELS, AccountCurrency } from '../account/models';
import { ExchangeApi } from './exchange-api';

interface RateRow {
  readonly currency: AccountCurrency;
  readonly rate: number;
}

// /exchange: what one unit of a currency buys of the others IronVault holds. The page only shows the
// rates the bank gives; it converts nothing itself, so no amount is ever computed in the browser
@Component({
  selector: 'iv-exchange-rates',
  imports: [
    DatePipe,
    DecimalPipe,
    LoadError,
    MatButton,
    MatButtonToggle,
    MatButtonToggleGroup,
    MatProgressBar,
  ],
  templateUrl: './exchange-rates.html',
  styleUrl: './exchange-rates.scss',
})
export class ExchangeRates {
  protected readonly currencies = ACCOUNT_CURRENCIES;
  protected readonly labels = ACCOUNT_CURRENCY_LABELS;
  protected readonly base = signal<AccountCurrency>('EUR');
  protected readonly rates = inject(ExchangeApi).ratesOf(this.base);

  // The other currencies in a fixed order, so the rows do not move when the base changes
  protected readonly rows = computed((): readonly RateRow[] => {
    if (!this.rates.hasValue()) {
      return [];
    }
    const { base, rates } = this.rates.value();
    return this.currencies.flatMap((currency) => {
      const rate = rates[currency];
      return currency === base || rate === undefined ? [] : [{ currency, rate }];
    });
  });
}
