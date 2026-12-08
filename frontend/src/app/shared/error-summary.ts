import { Component, computed, ElementRef, input, viewChild } from '@angular/core';
import { ValidationError } from '@angular/forms/signals';
import { MatIcon } from '@angular/material/icon';

let nextId = 0;

// What stops a form from going on, gathered on top of it after a refused Continue or submit. The form
// moves the focus here, so a screen reader reads the list at once and a sighted person sees it without
// scrolling; each message is a button that takes the person to its field. A field with several errors
// is listed once, with the first, as the field itself shows it
@Component({
  selector: 'iv-error-summary',
  imports: [MatIcon],
  template: `
    @if (shown().length > 0) {
      <div
        #box
        class="iv-message iv-message--problem"
        role="group"
        tabindex="-1"
        [attr.aria-labelledby]="titleId"
      >
        <mat-icon aria-hidden="true">error</mat-icon>
        <div>
          <h2 class="title" [id]="titleId">{{ title() }}</h2>
          <ul>
            @for (error of shown(); track $index) {
              <li>
                <button type="button" (click)="error.fieldTree?.().focusBoundControl()">
                  {{ error.message }}
                </button>
              </li>
            }
          </ul>
        </div>
      </div>
    }
  `,
  styles: `
    :host {
      display: block;
    }

    .iv-message {
      margin: 0;
    }

    .title {
      margin: 0;
      font-size: var(--iv-font-size-md);
    }

    ul {
      margin: var(--iv-space-1) 0 0;
      padding: 0;
      list-style: none;
    }

    button {
      padding: 0;
      border: 0;
      background: none;
      color: inherit;
      font: inherit;
      text-align: start;
      text-decoration: underline;
      cursor: pointer;
    }
  `,
})
export class ErrorSummary {
  readonly errors = input.required<readonly ValidationError.WithOptionalFieldTree[]>();
  readonly title = input($localize`:@@errorSummary.title:Check these before you go on`);

  protected readonly titleId = `iv-error-summary-${nextId++}`;
  protected readonly shown = computed(() =>
    this.errors().filter(
      (error, index, all) =>
        !error.fieldTree || all.findIndex((other) => other.fieldTree === error.fieldTree) === index,
    ),
  );

  private readonly box = viewChild<ElementRef<HTMLElement>>('box');

  // The form calls this once the summary is on the screen
  focus(): void {
    this.box()?.nativeElement.focus();
  }
}
