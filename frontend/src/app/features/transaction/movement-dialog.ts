import { HttpErrorResponse } from '@angular/common/http';
import {
  afterNextRender,
  Component,
  inject,
  Injector,
  linkedSignal,
  LOCALE_ID,
  signal,
} from '@angular/core';
import { form, FormField, FormRoot, maxLength, TreeValidationResult } from '@angular/forms/signals';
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
import { MatError, MatFormField, MatInput, MatLabel } from '@angular/material/input';
import { AmountField } from '../../shared/amount-field';
import { atMost } from '../../shared/form-messages';
import { formatIban } from '../../shared/iban-pipe';
import { amountRules, toAmount } from './amount';
import { MovementRequest, TransactionResponse } from './models';
import { moneyProblem } from './money-problem';
import { TransactionApi } from './transaction-api';

export interface MovementData {
  readonly iban: string;
  readonly currency: string;
  readonly kind: 'deposit' | 'withdrawal';
  // What the account holds now, shown under the amount
  readonly balance?: number;
}

// A deposit into or a withdrawal from one account. The dialog closes with the movement the API made,
// whose balanceAfter is the new balance; a refusal stays in the dialog with the API's reason
@Component({
  selector: 'iv-movement-dialog',
  imports: [
    AmountField,
    FormField,
    FormRoot,
    MatButton,
    MatDialogActions,
    MatDialogClose,
    MatDialogContent,
    MatDialogTitle,
    MatError,
    MatFormField,
    MatIcon,
    MatInput,
    MatLabel,
  ],
  templateUrl: './movement-dialog.html',
  styles: `
    mat-form-field {
      width: 100%;
    }

    .amount {
      margin-bottom: var(--iv-space-5);
    }
  `,
})
export class MovementDialog {
  private readonly api = inject(TransactionApi);
  private readonly locale = inject(LOCALE_ID);
  private readonly injector = inject(Injector);
  private readonly dialogRef =
    inject<MatDialogRef<MovementDialog, TransactionResponse>>(MatDialogRef);
  protected readonly data = inject<MovementData>(MAT_DIALOG_DATA);

  protected readonly deposit = this.data.kind === 'deposit';
  protected readonly iban = formatIban(this.data.iban);
  protected readonly problem = signal('');

  private readonly movement = signal({ amount: '', description: '' });
  // A new key for every new amount or description; the same one for every attempt to send them, so sending
  // again after a lost answer never moves the money twice (#374)
  private readonly idempotencyKey = linkedSignal({
    source: this.movement,
    computation: () => crypto.randomUUID(),
  });
  protected readonly movementForm = form(
    this.movement,
    (path) => {
      amountRules(path.amount);
      maxLength(path.description, 255, { message: atMost(255) });
    },
    { submission: { action: () => this.send() } },
  );

  // While the request runs the dialog cannot be dismissed: the money may move, and only the closing
  // with the movement tells the page to read the account again
  private async send(): Promise<TreeValidationResult> {
    this.problem.set('');
    this.dialogRef.disableClose = true;
    const { amount, description } = this.movement();
    const request: MovementRequest = {
      amount: toAmount(amount),
      ...(description.trim() ? { description: description.trim() } : {}),
    };
    try {
      const done = this.deposit
        ? await this.api.deposit(this.data.iban, request, this.idempotencyKey())
        : await this.api.withdraw(this.data.iban, request, this.idempotencyKey());
      this.dialogRef.close(done);
    } catch (error) {
      const message = moneyProblem(error, this.data.currency, this.locale);
      // Not enough money is about the amount: the reason and the balance go under it, and the
      // focus goes there to change it. Any other refusal is about the account, so it goes on top
      if (error instanceof HttpErrorResponse && error.status === 422) {
        afterNextRender(() => this.movementForm.amount().focusBoundControl(), {
          injector: this.injector,
        });
        return { kind: 'server', message, fieldTree: this.movementForm.amount };
      }
      this.problem.set(message);
    } finally {
      this.dialogRef.disableClose = false;
    }
    return undefined;
  }
}
