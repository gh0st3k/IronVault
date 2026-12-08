import { Component, computed, input, output } from '@angular/core';
import { MatButton } from '@angular/material/button';
import { MatIcon } from '@angular/material/icon';
import { problemMessage } from '../core/problem-detail';

// The error state of a page whose data did not load: the API's detail, never a status code alone, and
// a way to try again without reloading the whole app
@Component({
  selector: 'iv-load-error',
  imports: [MatButton, MatIcon],
  template: `
    <div class="iv-message iv-message--problem" role="alert">
      <mat-icon aria-hidden="true">error</mat-icon>
      <span class="text">{{ message() }}</span>
      <button matButton type="button" (click)="retry.emit()" i18n="@@action.retry">
        Try again
      </button>
    </div>
  `,
  styles: `
    .iv-message {
      align-items: center;
      margin: 0;
    }

    .text {
      flex: 1;
    }
  `,
})
export class LoadError {
  readonly error = input.required<unknown>();
  readonly retry = output<void>();

  protected readonly message = computed(() => problemMessage(this.error()));
}
