import { Component, inject } from '@angular/core';
import { MatButton } from '@angular/material/button';
import {
  MAT_DIALOG_DATA,
  MatDialogActions,
  MatDialogClose,
  MatDialogContent,
  MatDialogTitle,
} from '@angular/material/dialog';

export interface ConfirmData {
  readonly title: string;
  readonly message: string;
  // The words of the button that goes ahead, such as "Close account"
  readonly confirm: string;
  // The words of the button that backs out. "Cancel" when it is left out; a dialog whose confirm
  // button also says cancel (such as "Cancel card") names its way out another way, such as "Keep card"
  readonly dismiss?: string;
}

// Asks before something that cannot be undone, in the app's own dialog instead of window.confirm. It
// closes with true only when the user goes ahead; the back-out button, Escape and a click outside give false or
// nothing. The back-out button comes first, so it is the button that takes the focus
@Component({
  selector: 'iv-confirm-dialog',
  imports: [MatButton, MatDialogActions, MatDialogClose, MatDialogContent, MatDialogTitle],
  template: `
    <h2 mat-dialog-title>{{ data.title }}</h2>
    <mat-dialog-content>
      <p>{{ data.message }}</p>
    </mat-dialog-content>
    <mat-dialog-actions class="iv-actions">
      <button matButton type="button" [mat-dialog-close]="false">{{ dismiss }}</button>
      <button matButton="filled" type="button" [mat-dialog-close]="true">{{ data.confirm }}</button>
    </mat-dialog-actions>
  `,
})
export class ConfirmDialog {
  protected readonly data = inject<ConfirmData>(MAT_DIALOG_DATA);
  protected readonly dismiss = this.data.dismiss ?? $localize`:@@dialog.cancel:Cancel`;
}
