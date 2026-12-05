import { Component, inject, LOCALE_ID, signal } from '@angular/core';
import { form, FormField, FormRoot, maxLength } from '@angular/forms/signals';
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
import { formatIban } from '../../shared/iban-pipe';
import { amountRules, toAmount } from './amount';
import { MovementRequest, TransactionResponse } from './models';
import { moneyProblem } from './money-problem';
import { TransactionApi } from './transaction-api';

export interface MovementData {
  readonly iban: string;
  readonly currency: string;
  readonly kind: 'deposit' | 'withdrawal';
}

// A deposit into or a withdrawal from one account. The dialog closes with the movement the API made,
// whose balanceAfter is the new balance; a refusal stays in the dialog with the API's reason
@Component({
  selector: 'iv-movement-dialog',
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
  ],
  templateUrl: './movement-dialog.html',
  styles: `
    mat-form-field {
      width: 100%;
    }

    .amount {
      font-variant-numeric: tabular-nums;
      text-align: end;
    }
  `,
})
export class MovementDialog {
  private readonly api = inject(TransactionApi);
  private readonly locale = inject(LOCALE_ID);
  private readonly dialogRef = inject<MatDialogRef<MovementDialog, TransactionResponse>>(MatDialogRef);
  protected readonly data = inject<MovementData>(MAT_DIALOG_DATA);

  protected readonly deposit = this.data.kind === 'deposit';
  protected readonly iban = formatIban(this.data.iban);
  protected readonly problem = signal('');

  private readonly movement = signal({ amount: '', description: '' });
  protected readonly movementForm = form(
    this.movement,
    (path) => {
      amountRules(path.amount);
      maxLength(path.description, 255, { message: 'Use at most 255 characters.' });
    },
    { submission: { action: () => this.send() } },
  );

  // While the request runs the dialog cannot be dismissed: the money may move, and only the closing
  // with the movement tells the page to read the account again
  private async send(): Promise<undefined> {
    this.problem.set('');
    this.dialogRef.disableClose = true;
    const { amount, description } = this.movement();
    const request: MovementRequest = {
      amount: toAmount(amount),
      ...(description.trim() ? { description: description.trim() } : {}),
    };
    try {
      const done = this.deposit
        ? await this.api.deposit(this.data.iban, request)
        : await this.api.withdraw(this.data.iban, request);
      this.dialogRef.close(done);
    } catch (error) {
      this.problem.set(moneyProblem(error, this.data.currency, this.locale));
    } finally {
      this.dialogRef.disableClose = false;
    }
    return undefined;
  }
}
