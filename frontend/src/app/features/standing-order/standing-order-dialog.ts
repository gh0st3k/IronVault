import { Component, computed, inject, signal } from '@angular/core';
import {
  form,
  FormField,
  FormRoot,
  maxLength,
  required,
  TreeValidationResult,
  validate,
} from '@angular/forms/signals';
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
import { AmountField } from '../../shared/amount-field';
import { fieldErrorsOf } from '../../shared/field-errors';
import { atMost } from '../../shared/form-messages';
import { IbanField, ibanProblem } from '../../shared/iban-field';
import { compactIban, formatIban } from '../../shared/iban-pipe';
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
    AmountField,
    FormField,
    FormRoot,
    IbanField,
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

    .amount {
      margin-bottom: var(--iv-space-5);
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
      required(path.toIban, {
        message: $localize`:@@transfer.toIban.required:Enter the IBAN of the account that receives the money.`,
      });
      // Empty is the required rule's message; the shape and the check digits come first, like the
      // API checks them
      validate(path.toIban, ({ value }) => ibanProblem(value()));
      validate(path.toIban, ({ value }) =>
        value() !== '' && compactIban(value()) === this.data.iban
          ? {
              kind: 'same',
              message: $localize`:@@orders.toIban.same:Choose an account other than the one that pays.`,
            }
          : undefined,
      );
      amountRules(path.amount);
      maxLength(path.description, 255, { message: atMost(255) });
    },
    { submission: { action: () => this.send() } },
  );

  // While the request runs the dialog cannot be dismissed: only the closing with the order tells the
  // page to read the list again
  private async send(): Promise<TreeValidationResult> {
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
      return fieldErrorsOf(error, {
        toIban: this.orderForm.toIban,
        amount: this.orderForm.amount,
        description: this.orderForm.description,
        dayOfMonth: this.orderForm.dayOfMonth,
      });
    } finally {
      this.dialogRef.disableClose = false;
    }
    return undefined;
  }
}
