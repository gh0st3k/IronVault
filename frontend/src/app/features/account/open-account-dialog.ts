import { Component, inject, signal } from '@angular/core';
import { form, FormField, FormRoot } from '@angular/forms/signals';
import { MatButton } from '@angular/material/button';
import {
  MAT_DIALOG_DATA,
  MatDialogActions,
  MatDialogClose,
  MatDialogContent,
  MatDialogRef,
  MatDialogTitle,
} from '@angular/material/dialog';
import { MatButtonToggle, MatButtonToggleGroup } from '@angular/material/button-toggle';
import { MatIcon } from '@angular/material/icon';
import { problemMessage } from '../../core/problem-detail';
import { AccountApi } from './account-api';
import {
  ACCOUNT_CURRENCIES,
  ACCOUNT_CURRENCY_LABELS,
  ACCOUNT_TYPE_LABELS,
  ACCOUNT_TYPES,
  AccountRequest,
  AccountResponse,
} from './models';

export interface OpenAccountData {
  readonly customerId: string;
}

// Opens an account for the customer. The dialog closes with the new account, or with nothing when the
// user cancels; a refusal of the API (a closed customer is a 409) stays in the dialog with its reason
@Component({
  selector: 'iv-open-account-dialog',
  imports: [
    FormField,
    FormRoot,
    MatButton,
    MatButtonToggle,
    MatButtonToggleGroup,
    MatDialogActions,
    MatDialogClose,
    MatDialogContent,
    MatDialogTitle,
    MatIcon,
  ],
  templateUrl: './open-account-dialog.html',
  styles: `
    .choice {
      display: flex;
      flex-direction: column;
      gap: var(--iv-space-2);
      margin-bottom: var(--iv-space-5);
    }

    mat-button-toggle-group {
      display: flex;
    }

    mat-button-toggle {
      flex: 1;
    }

    .choice-label {
      color: var(--iv-color-slate);
      font-size: var(--iv-font-size-sm);
    }

    .choice-hint {
      margin: 0;
      padding-inline: var(--iv-space-4);
      color: var(--iv-color-slate);
      font-size: var(--iv-font-size-sm);
    }
  `,
})
export class OpenAccountDialog {
  private readonly api = inject(AccountApi);
  private readonly dialogRef = inject<MatDialogRef<OpenAccountDialog, AccountResponse>>(MatDialogRef);
  private readonly data = inject<OpenAccountData>(MAT_DIALOG_DATA);

  protected readonly types = ACCOUNT_TYPES;
  protected readonly typeLabels = ACCOUNT_TYPE_LABELS;
  protected readonly currencies = ACCOUNT_CURRENCIES;
  protected readonly currencyLabels = ACCOUNT_CURRENCY_LABELS;
  protected readonly problem = signal('');

  // Both fields always hold one of the API's values, so the form has nothing to validate
  private readonly choice = signal<AccountRequest>({ type: 'CHECKING', currency: 'EUR' });
  protected readonly openForm = form(this.choice, { submission: { action: () => this.open() } });

  private async open(): Promise<undefined> {
    this.problem.set('');
    try {
      this.dialogRef.close(await this.api.open(this.data.customerId, this.choice()));
    } catch (error) {
      this.problem.set(problemMessage(error));
    }
    return undefined;
  }
}
