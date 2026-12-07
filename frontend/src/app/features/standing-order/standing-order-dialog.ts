import { Component, computed, inject, signal } from '@angular/core';
import { form, FormField, FormRoot, maxLength, required, validate } from '@angular/forms/signals';
import { MatButton } from '@angular/material/button';
import {
  MAT_DIALOG_DATA,
  MatDialogActions,
  MatDialogClose,
  MatDialogContent,
  MatDialogRef,
  MatDialogTitle,
} from '@angular/material/dialog';
import { MatIcon } from '@angular/material/icon';
import { MatError, MatFormField, MatHint, MatInput, MatLabel } from '@angular/material/input';
import { MatOption, MatSelect } from '@angular/material/select';
import { problemMessage } from '../../core/problem-detail';
import { compactIban, formatIban, looksLikeIban } from '../../shared/iban-pipe';
import { amountRules, toAmount } from '../transaction/amount';
import { StandingOrderRequest, StandingOrderResponse } from './models';
import { StandingOrderApi } from './standing-order-api';
import { TODAY } from './today';

export interface StandingOrderData {
  readonly iban: string;
  readonly currency: string;
}

// The days an order can be paid on: 1 to 28, so every month has that day, February included.
// As text, because that is what the select of the form holds
export const ORDER_DAYS: readonly string[] = Array.from({ length: 28 }, (_, index) =>
  String(index + 1),
);

// A new standing order from one account: who receives the money, how much and on which day of every
// month. The dialog closes with the order the API made; a refusal stays in the dialog with the API's
// reason. No money moves here: the bank pays the order on its own when the day comes
@Component({
  selector: 'iv-standing-order-dialog',
  imports: [
    FormField,
    FormRoot,
    MatButton,
    MatDialogActions,
    MatDialogClose,
    MatDialogContent,
    MatDialogTitle,
    MatError,
    MatFormField,
    MatHint,
    MatIcon,
    MatInput,
    MatLabel,
    MatOption,
    MatSelect,
  ],
  templateUrl: './standing-order-dialog.html',
  styles: `
    mat-form-field {
      width: 100%;
    }

    // A field that grows with its hint keeps no room under it, so the distance to the next field
    // is set here
    .day {
      margin-block-end: var(--iv-space-3);
    }

    .amount {
      font-variant-numeric: tabular-nums;
      text-align: end;
    }
  `,
})
export class StandingOrderDialog {
  private readonly api = inject(StandingOrderApi);
  private readonly dialogRef =
    inject<MatDialogRef<StandingOrderDialog, StandingOrderResponse>>(MatDialogRef);
  protected readonly data = inject<StandingOrderData>(MAT_DIALOG_DATA);

  protected readonly iban = formatIban(this.data.iban);
  protected readonly days = ORDER_DAYS;
  protected readonly problem = signal('');

  // The day of the month it is today for the bank, which counts in UTC
  private readonly todaysDay = String(inject(TODAY)().getUTCDate());

  // The day starts as today's when an order can have it, so the first payment is the next thing
  // the bank does; after the 28th it starts as the 1st
  private readonly order = signal({
    toIban: '',
    amount: '',
    description: '',
    dayOfMonth: ORDER_DAYS.includes(this.todaysDay) ? this.todaysDay : ORDER_DAYS[0],
  });
  protected readonly paysToday = computed(() => this.order().dayOfMonth === this.todaysDay);

  protected readonly orderForm = form(
    this.order,
    (path) => {
      required(path.toIban, { message: 'Enter the IBAN of the account that receives the money.' });
      validate(path.toIban, ({ value }) => {
        // Empty is the required rule's message; only spaces get the shape message below
        if (value() === '') {
          return undefined;
        }
        if (!looksLikeIban(value())) {
          return { kind: 'iban', message: 'Enter an IBAN such as ES91 2100 0418 4502 0005 1332.' };
        }
        if (compactIban(value()) === this.data.iban) {
          return { kind: 'same', message: 'Choose an account other than the one that pays.' };
        }
        return undefined;
      });
      amountRules(path.amount);
      maxLength(path.description, 255, { message: 'Use at most 255 characters.' });
    },
    { submission: { action: () => this.send() } },
  );

  // While the request runs the dialog cannot be dismissed: only the closing with the order tells the
  // page to read the list again
  private async send(): Promise<undefined> {
    this.problem.set('');
    this.dialogRef.disableClose = true;
    const { toIban, amount, description, dayOfMonth } = this.order();
    const request: StandingOrderRequest = {
      toIban: compactIban(toIban),
      amount: toAmount(amount),
      ...(description.trim() ? { description: description.trim() } : {}),
      dayOfMonth: Number(dayOfMonth),
    };
    try {
      this.dialogRef.close(await this.api.create(this.data.iban, request));
    } catch (error) {
      this.problem.set(problemMessage(error));
    } finally {
      this.dialogRef.disableClose = false;
    }
    return undefined;
  }
}
