import {
  Component,
  computed,
  effect,
  ElementRef,
  input,
  model,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { FormValueControl, ValidationError } from '@angular/forms/signals';
import { MatIconButton } from '@angular/material/button';
import { ErrorStateMatcher } from '@angular/material/core';
import { MatIcon } from '@angular/material/icon';
import { MatError, MatFormField, MatInput, MatLabel, MatSuffix } from '@angular/material/input';

// One rule a new password must follow, as the list under the field shows it while it is typed
export interface PasswordRule {
  readonly label: string;
  readonly met: (password: string) => boolean;
}

let nextId = 0;

// A password field for any form: [formField]="form.password" binds it like an input. The eye button
// shows what was typed, which helps on a phone, and with rules the field lists them and ticks each
// one as it is met. Errors follow the app's other fields: they appear once the field is left
@Component({
  selector: 'iv-password-field',
  imports: [MatError, MatFormField, MatIcon, MatIconButton, MatInput, MatLabel, MatSuffix],
  template: `
    <mat-form-field>
      <mat-label>{{ label() }}</mat-label>
      <input
        #control
        matInput
        [type]="shown() ? 'text' : 'password'"
        [value]="value()"
        (input)="value.set(control.value)"
        (blur)="touch.emit()"
        [name]="name()"
        [required]="required()"
        [disabled]="disabled()"
        [autocomplete]="autocomplete()"
        [errorStateMatcher]="matcher"
        [aria-describedby]="rules().length ? rulesId : ''"
        autocapitalize="off"
        spellcheck="false"
      />
      <button
        matIconButton
        matSuffix
        type="button"
        i18n-aria-label="@@password.show"
        aria-label="Show password"
        [attr.aria-pressed]="shown()"
        [disabled]="disabled()"
        (click)="shown.set(!shown())"
      >
        <mat-icon aria-hidden="true">{{ shown() ? 'visibility_off' : 'visibility' }}</mat-icon>
      </button>
      @if (errors()[0]; as error) {
        <mat-error>{{ error.message }}</mat-error>
      }
    </mat-form-field>
    @if (rules().length) {
      <ul class="rules" [id]="rulesId">
        @for (rule of ruleStates(); track rule.label) {
          <li [class.met]="rule.met">
            <mat-icon aria-hidden="true">{{
              rule.met ? 'check_circle' : 'radio_button_unchecked'
            }}</mat-icon>
            <span>{{ rule.label }}</span>
            @if (rule.met) {
              <span class="cdk-visually-hidden" i18n="@@password.ruleMet">(done)</span>
            }
          </li>
        }
      </ul>
    }
  `,
  styleUrl: './password-field.scss',
})
export class PasswordField implements FormValueControl<string> {
  // The state Signal Forms binds through [formField]
  readonly value = model('');
  readonly errors = input<readonly ValidationError.WithOptionalFieldTree[]>([]);
  readonly invalid = input(false);
  readonly touched = input(false);
  readonly disabled = input(false);
  readonly required = input(false);
  readonly name = input('');
  readonly touch = output<void>();

  readonly label = input($localize`:@@password.label:Password`);
  // current-password to log in, new-password to choose one: password managers fill the first and
  // offer to generate the second
  readonly autocomplete = input<'current-password' | 'new-password'>('current-password');
  readonly rules = input<readonly PasswordRule[]>([]);

  protected readonly shown = signal(false);
  protected readonly rulesId = `iv-password-rules-${nextId++}`;
  protected readonly ruleStates = computed(() =>
    this.rules().map((rule) => ({ label: rule.label, met: rule.met(this.value()) })),
  );

  // The input inside is not bound with [formField], so Material cannot see the field's state by
  // itself: this matcher tells it when to draw the field in error, and the effect asks it again
  private readonly showError = computed(() => this.invalid() && this.touched());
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
}
