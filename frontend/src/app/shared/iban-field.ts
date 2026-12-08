import {
  Component,
  computed,
  effect,
  ElementRef,
  input,
  model,
  output,
  viewChild,
} from '@angular/core';
import { FormValueControl, ValidationError, ValidationResult } from '@angular/forms/signals';
import { ErrorStateMatcher } from '@angular/material/core';
import { MatIcon } from '@angular/material/icon';
import { MatError, MatFormField, MatHint, MatInput, MatLabel } from '@angular/material/input';
import { compactIban, groupIban, ibanChecksumOk, ibanComplete, looksLikeIban } from './iban-pipe';

// What is wrong with a typed IBAN before the API is asked: its shape, the length of a Spanish one,
// then its check digits. Empty is left to the form's required rule, so one message shows at a time
export function ibanProblem(value: string): ValidationResult {
  if (value === '') {
    return undefined;
  }
  if (!looksLikeIban(value)) {
    return {
      kind: 'iban',
      message: $localize`:@@iban.format:Enter an IBAN such as ES91 2100 0418 4502 0005 1332.`,
    };
  }
  if (compactIban(value).startsWith('ES') && !ibanComplete(value)) {
    return {
      kind: 'length',
      message: $localize`:@@iban.length:A Spanish IBAN has 24 characters: ES and 22 digits.`,
    };
  }
  if (!ibanChecksumOk(value)) {
    return {
      kind: 'checksum',
      message: $localize`:@@iban.checksum:This IBAN is not valid. Check each character.`,
    };
  }
  return undefined;
}

// An IBAN field for any form, bound with [formField] like an input. It puts what is typed or pasted
// in groups of four, as on a bank card or a bill, and keeps the caret where the person was typing.
// A Spanish IBAN is judged as soon as its last character is in: a typo shows at once, and a tick
// under the field says the check digits are right. The form gets the grouped text; compactIban takes
// the spaces out
@Component({
  selector: 'iv-iban-field',
  imports: [MatError, MatFormField, MatHint, MatIcon, MatInput, MatLabel],
  template: `
    <mat-form-field>
      <mat-label>{{ label() }}</mat-label>
      <input
        #control
        matInput
        class="iv-figures"
        type="text"
        autocomplete="off"
        autocapitalize="characters"
        spellcheck="false"
        placeholder="ES00 0000 0000 0000 0000 0000"
        [value]="value()"
        (input)="regroup($event)"
        (blur)="touch.emit()"
        [name]="name()"
        [required]="required()"
        [disabled]="disabled()"
        [errorStateMatcher]="matcher"
      />
      <!-- The tick goes under the well, not in it: in the well it would take the room of the last
           group on a phone. The line under a field is read out when it changes -->
      @if (verified()) {
        <mat-hint class="verified">
          <mat-icon aria-hidden="true">check_circle</mat-icon>
          <ng-container i18n="@@iban.verified">The check digits are right</ng-container>
        </mat-hint>
      } @else if (hint()) {
        <mat-hint>{{ hint() }}</mat-hint>
      }
      @if (errors()[0]; as error) {
        <mat-error>{{ error.message }}</mat-error>
      }
    </mat-form-field>
  `,
  styles: `
    :host {
      display: block;
    }

    mat-form-field {
      inline-size: 100%;
    }

    .verified {
      display: inline-flex;
      align-items: center;
      gap: var(--iv-space-1);
      color: var(--iv-color-ink);

      mat-icon {
        inline-size: var(--iv-font-size-md);
        block-size: var(--iv-font-size-md);
        font-size: var(--iv-font-size-md);
      }
    }
  `,
})
export class IbanField implements FormValueControl<string> {
  // The state Signal Forms binds through [formField]
  readonly value = model('');
  readonly errors = input<readonly ValidationError.WithOptionalFieldTree[]>([]);
  readonly invalid = input(false);
  readonly touched = input(false);
  readonly disabled = input(false);
  readonly required = input(false);
  readonly name = input('');
  readonly touch = output<void>();

  readonly label = input('IBAN');
  readonly hint = input('');

  // A complete IBAN shows its error while it is still being typed; a shorter one waits until the
  // field is left, so nobody is told off for an IBAN they have not finished
  private readonly complete = computed(() => ibanComplete(this.value()));
  private readonly showError = computed(
    () => this.invalid() && (this.touched() || this.complete()),
  );
  protected readonly verified = computed(() => this.complete() && !this.invalid());

  // The input inside is not bound with [formField], so Material cannot see the field's state by
  // itself: this matcher tells it when to draw the field in error, and the effect asks it again
  protected readonly matcher: ErrorStateMatcher = { isErrorState: () => this.showError() };
  private readonly matInput = viewChild(MatInput);
  private readonly control = viewChild<ElementRef<HTMLInputElement>>('control');

  constructor() {
    effect(() => {
      this.showError();
      this.matInput()?.updateErrorState();
    });
  }

  // Signal Forms calls this to bring the person to the field, as after a refused submit
  focus(options?: FocusOptions): void {
    this.control()?.nativeElement.focus(options);
  }

  protected regroup(event: Event): void {
    const control = event.target as HTMLInputElement;
    let text = control.value;
    let caret = control.selectionStart ?? text.length;
    // Backspace just after a group's space takes only the space, which grouping would put back at
    // once: the character before it goes too, as the person meant
    if (
      event instanceof InputEvent &&
      event.inputType === 'deleteContentBackward' &&
      caret > 0 &&
      this.value()[caret] === ' '
    ) {
      text = text.slice(0, caret - 1) + text.slice(caret);
      caret -= 1;
    }
    const grouped = groupIban(text);
    const position = caretIn(grouped, significantBefore(text, caret));
    control.value = grouped;
    control.setSelectionRange(position, position);
    this.value.set(grouped);
  }
}

// How many letters and digits come before the caret, the ones grouping keeps. A pasted "IBAN " in
// front is dropped by groupIban, so its four letters do not count
function significantBefore(text: string, caret: number): number {
  const kept = text.slice(0, caret).replace(/[^A-Za-z0-9]/g, '');
  const dropped = /^iban/i.test(text.replace(/[^A-Za-z0-9]/g, '')) ? 4 : 0;
  return Math.max(0, kept.length - dropped);
}

// Where the caret goes in the grouped text: just after the same number of letters and digits
function caretIn(grouped: string, count: number): number {
  let seen = 0;
  for (let index = 0; index < grouped.length; index++) {
    if (seen === count) {
      return index;
    }
    if (grouped[index] !== ' ') {
      seen++;
    }
  }
  return grouped.length;
}
