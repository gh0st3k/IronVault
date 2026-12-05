import { formatDate } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import {
  afterNextRender,
  Component,
  ElementRef,
  inject,
  Injector,
  linkedSignal,
  signal,
  viewChild,
} from '@angular/core';
import {
  email,
  form,
  FormField,
  FormRoot,
  maxLength,
  minLength,
  PathKind,
  pattern,
  required,
  SchemaPath,
  SchemaPathRules,
  TreeValidationResult,
  validate,
  ValidationError,
} from '@angular/forms/signals';
import { MatButton } from '@angular/material/button';
import { MatIcon } from '@angular/material/icon';
import { MatError, MatFormField, MatHint, MatInput, MatLabel } from '@angular/material/input';
import { MatOption, MatSelect } from '@angular/material/select';
import { Router, RouterLink } from '@angular/router';
import { Session } from '../../core/auth/session';
import { problemMessage, problemOf } from '../../core/problem-detail';
import { GuestFrame } from '../../shared/guest-frame';
import { CustomerApi } from './customer-api';
import { CustomerRequest, DOCUMENT_TYPE_LABELS, DOCUMENT_TYPES, DocumentType } from './models';

// What the form holds while the visitor types: every field as text, as the inputs give it
interface Registration {
  readonly documentType: DocumentType;
  readonly documentCountry: string;
  readonly documentNumber: string;
  readonly firstName: string;
  readonly firstSurname: string;
  readonly secondSurname: string;
  readonly birthDate: string;
  readonly email: string;
  readonly phone: string;
  readonly address: string;
  readonly password: string;
  readonly confirmPassword: string;
}

// /register: a visitor becomes a customer. The checks mirror the API's so most mistakes show at once,
// but the API has the last word: it also checks the document number and the age, and answers with
// the fields it refuses
@Component({
  selector: 'iv-register',
  imports: [
    FormField,
    FormRoot,
    GuestFrame,
    MatButton,
    MatError,
    MatFormField,
    MatHint,
    MatIcon,
    MatInput,
    MatLabel,
    MatOption,
    MatSelect,
    RouterLink,
  ],
  templateUrl: './register.html',
  styleUrl: './register.scss',
})
export class Register {
  private readonly api = inject(CustomerApi);
  private readonly session = inject(Session);
  private readonly router = inject(Router);
  private readonly injector = inject(Injector);
  private readonly alert = viewChild<ElementRef<HTMLElement>>('alert');

  protected readonly documentTypes = DOCUMENT_TYPES.map((type) => ({
    type,
    label: DOCUMENT_TYPE_LABELS[type],
  }));
  private readonly registration = signal<Registration>({
    documentType: 'DNI',
    documentCountry: 'ES',
    documentNumber: '',
    firstName: '',
    firstSurname: '',
    secondSurname: '',
    birthDate: '',
    email: '',
    phone: '',
    address: '',
    password: '',
    confirmPassword: '',
  });

  // The refusal on top, and what the API said about fields this form does not have. Both go as soon
  // as the visitor changes any field: they describe the values that were sent, not the new ones
  protected readonly problem = linkedSignal({ source: this.registration, computation: () => '' });
  protected readonly otherProblems = linkedSignal<Registration, readonly string[]>({
    source: this.registration,
    computation: () => [],
  });

  protected readonly registerForm = form(
    this.registration,
    (path) => {
      filledIn(path.documentCountry, 'Enter the country of the document.');
      pattern(path.documentCountry, /^\s*[A-Za-z]{2}\s*$/, {
        message: 'Use the 2 letters of the country, such as ES.',
      });
      filledIn(path.documentNumber, 'Enter the number of the document.');
      maxLength(path.documentNumber, 20, { message: 'Use at most 20 characters.' });

      filledIn(path.firstName, 'Enter your first name.');
      maxLength(path.firstName, 100, { message: 'Use at most 100 characters.' });
      filledIn(path.firstSurname, 'Enter your first surname.');
      maxLength(path.firstSurname, 100, { message: 'Use at most 100 characters.' });
      maxLength(path.secondSurname, 100, { message: 'Use at most 100 characters.' });
      required(path.birthDate, { message: 'Enter your date of birth.' });
      validate(path.birthDate, ({ value }) =>
        value() && value() >= today() ? { kind: 'past', message: 'Enter a date in the past.' } : undefined,
      );

      filledIn(path.email, 'Enter your email.');
      email(path.email, { message: 'Enter an email such as ana@example.com.' });
      maxLength(path.email, 320, { message: 'Use at most 320 characters.' });
      filledIn(path.phone, 'Enter your phone number.');
      maxLength(path.phone, 50, { message: 'Use at most 50 characters.' });
      filledIn(path.address, 'Enter your address.');
      maxLength(path.address, 100, { message: 'Use at most 100 characters.' });

      filledIn(path.password, 'Choose a password.');
      minLength(path.password, 8, { message: 'Use 8 to 128 characters.' });
      maxLength(path.password, 128, { message: 'Use 8 to 128 characters.' });
      filledIn(path.confirmPassword, 'Repeat the password.');
      validate(path.confirmPassword, ({ value, valueOf }) =>
        value() && value() !== valueOf(path.password)
          ? { kind: 'match', message: 'The passwords do not match.' }
          : undefined,
      );
    },
    { submission: { action: () => this.register() } },
  );

  private async register(): Promise<TreeValidationResult> {
    this.problem.set('');
    this.otherProblems.set([]);
    const request = toRequest(this.registration());
    try {
      await this.api.register(request);
    } catch (error) {
      // The form is long: whatever explains the refusal gets the focus, so the page scrolls to it
      const taken = takenField(error);
      if (taken) {
        this.registerForm[taken]().focusBoundControl();
        return { kind: 'server', message: problemMessage(error), fieldTree: this.registerForm[taken] };
      }
      this.problem.set(problemMessage(error));
      const errors = Object.entries(problemOf(error)?.errors ?? {});
      this.otherProblems.set(
        errors.filter(([name]) => !this.isField(name)).map(([, message]) => message),
      );
      afterNextRender(() => this.alert()?.nativeElement.focus(), { injector: this.injector });
      return this.fieldErrors(errors);
    }
    // The customer exists now: log in with what they just typed, as the login page would
    try {
      await this.session.login({ email: request.email, password: request.password });
    } catch {
      // The account exists, and registering again would be refused: the login page says so
      this.session.leaveNotice('Your account was created. Log in to continue.');
      await this.router.navigateByUrl('/login');
      return undefined;
    }
    await this.router.navigateByUrl('/accounts');
    return undefined;
  }

  // A 400 names each refused field with the name of the request body, which is also the name of the
  // form field. Signal Forms show these errors under their fields until the visitor changes the value
  private fieldErrors(
    errors: readonly (readonly [string, string])[],
  ): ValidationError.WithOptionalFieldTree[] {
    return errors
      .filter(([name]) => this.isField(name))
      .map(([name, message]) => ({
        kind: 'server',
        message,
        fieldTree: this.registerForm[name as keyof Registration],
      }));
  }

  // Own keys only: "toString" or "constructor" from the API must not count as fields of the form
  private isField(name: string): name is keyof Registration {
    return Object.hasOwn(this.registration(), name);
  }
}

// The body of the request: text trimmed as the API stores it, the country in capitals, and no second
// surname when there is none. Passwords go exactly as typed
function toRequest(registration: Registration): CustomerRequest {
  const secondSurname = registration.secondSurname.trim();
  return {
    documentType: registration.documentType,
    documentCountry: registration.documentCountry.trim().toUpperCase(),
    documentNumber: registration.documentNumber.trim(),
    password: registration.password,
    confirmPassword: registration.confirmPassword,
    firstName: registration.firstName.trim(),
    firstSurname: registration.firstSurname.trim(),
    ...(secondSurname ? { secondSurname } : {}),
    email: registration.email.trim(),
    phone: registration.phone.trim(),
    address: registration.address.trim(),
    birthDate: registration.birthDate,
  };
}

// A 409 means the document or the email belongs to a customer already, and its detail says which
// ("A customer with this email already exists"), so the message can sit under that field
function takenField(error: unknown): 'email' | 'documentNumber' | undefined {
  if (!(error instanceof HttpErrorResponse) || error.status !== 409) {
    return undefined;
  }
  const detail = problemOf(error)?.detail ?? '';
  if (/\bemail\b/i.test(detail)) {
    return 'email';
  }
  return /\bdocument\b/i.test(detail) ? 'documentNumber' : undefined;
}

// Required, as the API's @NotBlank means it: the required rule only refuses an empty value, and a
// value of only spaces would reach the API empty once trimmed, or blank for a password
function filledIn<TPathKind extends PathKind>(
  path: SchemaPath<string, SchemaPathRules.Supported, TPathKind>,
  message: string,
): void {
  required(path, { message });
  validate(path, ({ value }) =>
    value() !== '' && value().trim() === '' ? { kind: 'required', message } : undefined,
  );
}

// Today as an ISO date in the visitor's time zone, the form a date input gives
function today(): string {
  return formatDate(Date.now(), 'yyyy-MM-dd', 'en-US');
}
