import { CurrencyPipe, getCurrencySymbol } from '@angular/common';
import {
  Component,
  computed,
  ElementRef,
  inject,
  input,
  LOCALE_ID,
  model,
  output,
  viewChild,
} from '@angular/core';
import { FormValueControl, ValidationError } from '@angular/forms/signals';

let nextId = 0;

// The amount of a payment, the main thing on the screen: large figures with the currency's symbol on the side
// the language writes it,
// the keyboard of numbers on a phone, and the balance of the account under it. The text stays as it
// was typed, so the form's amount rules (amount.ts) judge it, and the API gets toAmount of it
@Component({
  selector: 'iv-amount-field',
  imports: [CurrencyPipe],
  template: `
    <div class="well" [class.invalid]="showError()" [class.disabled]="disabled()" (click)="focus()">
      <label class="label" [for]="id">{{ label() }}</label>
      <div class="figure">
        @if (!symbolAfter()) {
          <span class="symbol" [class.empty]="value() === ''" aria-hidden="true">{{ symbol() }}</span>
        }
        <input
          #control
          class="input"
          type="text"
          inputmode="decimal"
          autocomplete="off"
          placeholder="0"
          [id]="id"
          [value]="value()"
          (input)="value.set(control.value)"
          (blur)="touch.emit()"
          [name]="name()"
          [required]="required()"
          [disabled]="disabled()"
          [attr.aria-invalid]="showError()"
          [attr.aria-describedby]="describedBy()"
        />
        @if (symbolAfter()) {
          <span class="symbol" [class.empty]="value() === ''" aria-hidden="true">{{ symbol() }}</span>
        }
      </div>
    </div>
    @if (shownError(); as error) {
      <p class="error" [id]="errorId">{{ error.message }}</p>
    }
    @if (balance() !== undefined) {
      <p class="balance" [id]="balanceId" i18n="@@amount.balance">
        Balance {{ balance() | currency: currency() }}
      </p>
    }
  `,
  styleUrl: './amount-field.scss',
})
export class AmountField implements FormValueControl<string> {
  // The state Signal Forms binds through [formField]
  readonly value = model('');
  readonly errors = input<readonly ValidationError.WithOptionalFieldTree[]>([]);
  readonly invalid = input(false);
  readonly touched = input(false);
  readonly disabled = input(false);
  readonly required = input(false);
  readonly name = input('');
  readonly touch = output<void>();

  readonly label = input($localize`:@@amount.label:Amount`);
  // The ISO code of the account's currency, such as EUR
  readonly currency = input.required<string>();
  // What the account holds now, when the person should see it while typing: before taking money out
  readonly balance = input<number | undefined>(undefined);

  private readonly locale = inject(LOCALE_ID);
  protected readonly symbol = computed(() =>
    getCurrencySymbol(this.currency(), 'narrow', this.locale),
  );
  // English writes the symbol before the figures (€25.00), Spanish and Galician after them (25,00 €).
  // Intl knows the pattern of each language, so no list of languages is kept here
  protected readonly symbolAfter = computed(() => {
    const parts = new Intl.NumberFormat(this.locale, {
      style: 'currency',
      currency: this.currency(),
    }).formatToParts(0);
    const at = (type: string) => parts.findIndex((part) => part.type === type);
    return at('currency') > at('integer');
  });

  protected readonly id = `iv-amount-${nextId++}`;
  protected readonly errorId = `${this.id}-error`;
  protected readonly balanceId = `${this.id}-balance`;

  // Like the app's other fields, the error waits until the field is left or the form is sent
  protected readonly showError = computed(() => this.invalid() && this.touched());
  protected readonly shownError = computed(() => (this.showError() ? this.errors()[0] : undefined));
  protected readonly describedBy = computed(() => {
    const ids = [
      this.shownError() ? this.errorId : '',
      this.balance() !== undefined ? this.balanceId : '',
    ];
    return ids.filter((id) => id !== '').join(' ') || null;
  });

  private readonly control = viewChild<ElementRef<HTMLInputElement>>('control');

  // Signal Forms calls this to bring the person to the field; a click anywhere on the well does too
  focus(options?: FocusOptions): void {
    this.control()?.nativeElement.focus(options);
  }
}
