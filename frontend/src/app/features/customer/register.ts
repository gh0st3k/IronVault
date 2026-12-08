import { DatePipe, formatDate } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import {
  afterNextRender,
  Component,
  computed,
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
  hidden,
  maxLength,
  minLength,
  pattern,
  required,
  submit,
  TreeValidationResult,
  validate,
  ValidationError,
} from '@angular/forms/signals';
import { MatButton } from '@angular/material/button';
import { MatButtonToggle, MatButtonToggleGroup } from '@angular/material/button-toggle';
import { MatIcon } from '@angular/material/icon';
import { MatError, MatFormField, MatHint, MatInput, MatLabel } from '@angular/material/input';
import { Router, RouterLink } from '@angular/router';
import { Session } from '../../core/auth/session';
import { problemMessage, problemOf } from '../../core/problem-detail';
import { ErrorSummary } from '../../shared/error-summary';
import { atMost } from '../../shared/form-messages';
import { GuestFrame } from '../../shared/guest-frame';
import { PasswordField, PasswordRule } from '../../shared/password-field';
import { StepProgress } from '../../shared/step-progress';
import { CustomerApi } from './customer-api';
import { filledIn } from './filled-in';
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

type StepId = 'document' | 'about' | 'contact' | 'password' | 'review';

interface Step {
  readonly id: StepId;
  readonly title: string;
  readonly lead: string;
  readonly fields: readonly (keyof Registration)[];
}

// One topic per step, in the order a bank's paper form asks them; the last one reads everything back
const STEPS: readonly Step[] = [
  {
    id: 'document',
    title: $localize`:@@register.step.document:Your identity document`,
    lead: $localize`:@@register.step.document.lead:The bank needs it to know who opens the account.`,
    fields: ['documentType', 'documentCountry', 'documentNumber'],
  },
  {
    id: 'about',
    title: $localize`:@@register.step.about:About you`,
    lead: $localize`:@@register.step.about.lead:As written on your document.`,
    fields: ['firstName', 'firstSurname', 'secondSurname', 'birthDate'],
  },
  {
    id: 'contact',
    title: $localize`:@@register.step.contact:How we reach you`,
    lead: $localize`:@@register.step.contact.lead:You log in with this email.`,
    fields: ['email', 'phone', 'address'],
  },
  {
    id: 'password',
    title: $localize`:@@register.step.password:Choose a password`,
    lead: $localize`:@@register.step.password.lead:With your email, it opens your account.`,
    fields: ['password', 'confirmPassword'],
  },
  {
    id: 'review',
    title: $localize`:@@register.step.review:Check your details`,
    lead: $localize`:@@register.step.review.lead:Nothing is sent until you create the account.`,
    fields: [],
  },
];

// What each document is, under the segments, which only show its short name
const DOCUMENT_TYPE_HINTS: Readonly<Record<DocumentType, string>> = {
  DNI: $localize`:@@register.hint.dni:Spanish identity card`,
  NIE: $localize`:@@register.hint.nie:Foreigner identity number`,
  PASSPORT: $localize`:@@register.hint.passport:Issued by any country`,
};

// The rules of CustomerRequest for a password, listed under the field while it is typed
const PASSWORD_RULES: readonly PasswordRule[] = [
  {
    label: $localize`:@@register.rule.length:At least 8 characters`,
    met: (password) => password.length >= 8,
  },
  {
    label: $localize`:@@register.rule.notBlank:Not only spaces`,
    met: (password) => password.trim() !== '',
  },
];

// /register: a visitor becomes a customer, one topic per step. The checks mirror the API's so most
// mistakes show at the step that has them, but the API has the last word: it also checks the document
// number, and answers with the fields it refuses
@Component({
  selector: 'iv-register',
  imports: [
    DatePipe,
    ErrorSummary,
    FormField,
    GuestFrame,
    MatButton,
    MatButtonToggle,
    MatButtonToggleGroup,
    MatError,
    MatFormField,
    MatHint,
    MatIcon,
    MatInput,
    MatLabel,
    PasswordField,
    RouterLink,
    StepProgress,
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
  private readonly heading = viewChild<ElementRef<HTMLElement>>('heading');
  private readonly summary = viewChild(ErrorSummary);

  protected readonly steps = STEPS;
  protected readonly passwordRules = PASSWORD_RULES;
  protected readonly today = today();
  protected readonly documentTypes = DOCUMENT_TYPES.map((type) => ({
    type,
    label: type === 'PASSPORT' ? $localize`:@@document.passport:Passport` : type,
  }));
  protected readonly documentTypeLabels = DOCUMENT_TYPE_LABELS;
  protected readonly documentTypeHints = DOCUMENT_TYPE_HINTS;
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

  protected readonly stepIndex = signal(0);
  protected readonly step = computed(() => STEPS[this.stepIndex()]);
  // Set when Continue was refused on this step: the summary then lists what is left to fix
  protected readonly attempted = signal(false);
  // Set by an Edit button of the review: Continue then goes straight back to the review
  private readonly editing = signal(false);

  protected readonly registerForm = form(
    this.registration,
    (path) => {
      // A DNI or a NIE is always Spanish, and the API refuses any other country for them: only a
      // passport asks for one
      hidden(path.documentCountry, {
        when: ({ valueOf }) => valueOf(path.documentType) !== 'PASSPORT',
      });
      filledIn(
        path.documentCountry,
        $localize`:@@register.country.required:Enter the country of the document.`,
      );
      pattern(path.documentCountry, /^\s*[A-Za-z]{2}\s*$/, {
        message: $localize`:@@register.country.pattern:Use the 2 letters of the country, such as ES.`,
      });
      filledIn(
        path.documentNumber,
        $localize`:@@register.documentNumber.required:Enter the number of the document.`,
      );
      maxLength(path.documentNumber, 20, { message: atMost(20) });

      filledIn(path.firstName, $localize`:@@register.firstName.required:Enter your first name.`);
      maxLength(path.firstName, 100, { message: atMost(100) });
      filledIn(
        path.firstSurname,
        $localize`:@@register.firstSurname.required:Enter your first surname.`,
      );
      maxLength(path.firstSurname, 100, { message: atMost(100) });
      maxLength(path.secondSurname, 100, { message: atMost(100) });
      required(path.birthDate, {
        message: $localize`:@@register.birthDate.required:Enter your date of birth.`,
      });
      validate(path.birthDate, ({ value }) => {
        if (value() && value() >= today()) {
          return {
            kind: 'past',
            message: $localize`:@@register.birthDate.past:Enter a date in the past.`,
          };
        }
        // The API opens accounts only for adults (CustomerService.MINIMUM_AGE)
        if (value() && value() > adultBorn()) {
          return {
            kind: 'age',
            message: $localize`:@@register.birthDate.adult:You must be 18 or older to open an account.`,
          };
        }
        return undefined;
      });

      filledIn(path.email, $localize`:@@form.email.required:Enter your email.`);
      email(path.email, {
        message: $localize`:@@form.email.invalid:Enter an email such as ana@example.com.`,
      });
      maxLength(path.email, 320, { message: atMost(320) });
      filledIn(path.phone, $localize`:@@form.phone.required:Enter your phone number.`);
      maxLength(path.phone, 50, { message: atMost(50) });
      filledIn(path.address, $localize`:@@form.address.required:Enter your address.`);
      maxLength(path.address, 100, { message: atMost(100) });

      filledIn(path.password, $localize`:@@register.password.required:Choose a password.`);
      minLength(path.password, 8, {
        message: $localize`:@@register.password.length:Use 8 to 128 characters.`,
      });
      maxLength(path.password, 128, {
        message: $localize`:@@register.password.length:Use 8 to 128 characters.`,
      });
      filledIn(
        path.confirmPassword,
        $localize`:@@register.confirmPassword.required:Repeat the password.`,
      );
      validate(path.confirmPassword, ({ value, valueOf }) =>
        value() && value() !== valueOf(path.password)
          ? {
              kind: 'match',
              message: $localize`:@@register.confirmPassword.match:The passwords do not match.`,
            }
          : undefined,
      );
    },
    {
      submission: {
        action: () => this.register(),
        // Every step was checked on the way, so this only happens after going back to change a field
        onInvalid: () => this.showFirstInvalidStep(),
      },
    },
  );

  // What the API said about the document type, shown under the segments like a field's error
  protected readonly documentTypeError = computed(() => {
    const state = this.registerForm.documentType();
    return state.touched() ? state.errors()[0]?.message : undefined;
  });

  // The errors of the fields on the current step, for the summary on top of it
  protected readonly stepErrors = computed(() =>
    this.step()
      .fields.filter((name) => !this.registerForm[name]().hidden())
      .flatMap((name) => this.registerForm[name]().errors()),
  );

  // The submit button of every step: Continue, or Create account on the review. A refused step shows
  // its errors under the fields and in the summary, which takes the focus
  protected async continue(): Promise<void> {
    if (this.step().id === 'review') {
      await submit(this.registerForm);
      return;
    }
    for (const name of this.step().fields) {
      this.registerForm[name]().markAsTouched();
    }
    if (this.stepErrors().length > 0) {
      this.attempted.set(true);
      afterNextRender(() => this.summary()?.focus(), { injector: this.injector });
      return;
    }
    this.goTo(this.editing() ? STEPS.length - 1 : this.stepIndex() + 1);
  }

  protected back(): void {
    this.editing.set(false);
    this.goTo(this.stepIndex() - 1);
  }

  protected edit(step: StepId): void {
    this.editing.set(true);
    this.goTo(STEPS.findIndex((each) => each.id === step));
  }

  // A new step gets the focus on its heading, so a screen reader starts reading it from the top
  private goTo(index: number): void {
    this.stepIndex.set(index);
    this.attempted.set(false);
    afterNextRender(() => this.heading()?.nativeElement.focus(), { injector: this.injector });
  }

  // The step that holds the first field in error, shown with its summary
  private showFirstInvalidStep(): void {
    const index = STEPS.findIndex((step) =>
      step.fields.some(
        (name) => !this.registerForm[name]().hidden() && this.registerForm[name]().invalid(),
      ),
    );
    if (index >= 0) {
      this.stepIndex.set(index);
      this.editing.set(false);
      this.attempted.set(true);
      afterNextRender(() => this.summary()?.focus(), { injector: this.injector });
    }
  }

  // The step of a field, opened so the person sees what the API said under it
  private showStepOf(name: keyof Registration): void {
    this.stepIndex.set(STEPS.findIndex((step) => step.fields.includes(name)));
    this.editing.set(false);
    this.attempted.set(false);
  }

  private async register(): Promise<TreeValidationResult> {
    this.problem.set('');
    this.otherProblems.set([]);
    const request = toRequest(this.registration());
    try {
      await this.api.register(request);
    } catch (error) {
      // Whatever explains the refusal gets the focus: the field it names, on its own step, or the
      // banner on top
      const taken = takenField(error);
      if (taken) {
        this.showStepOf(taken);
        afterNextRender(() => this.registerForm[taken]().focusBoundControl(), {
          injector: this.injector,
        });
        return {
          kind: 'server',
          message: problemMessage(error),
          fieldTree: this.registerForm[taken],
        };
      }
      this.problem.set(problemMessage(error));
      const errors = Object.entries(problemOf(error)?.errors ?? {});
      this.otherProblems.set(
        errors.filter(([name]) => !this.isField(name)).map(([, message]) => message),
      );
      const fieldErrors = this.fieldErrors(errors);
      const first = errors.find(([name]) => this.isField(name));
      if (first) {
        this.showStepOf(first[0] as keyof Registration);
      }
      afterNextRender(() => this.alert()?.nativeElement.focus(), { injector: this.injector });
      return fieldErrors;
    }
    // The customer exists now: log in with what they just typed, as the login page would
    try {
      await this.session.login({ email: request.email, password: request.password });
    } catch {
      // The account exists, and registering again would be refused: the login page says so
      this.session.leaveNotice(
        $localize`:@@register.created:Your account was created. Log in to continue.`,
      );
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

// The body of the request: text trimmed as the API stores it, the country in capitals (always ES for
// a DNI or a NIE), and no second surname when there is none. Passwords go exactly as typed
function toRequest(registration: Registration): CustomerRequest {
  const secondSurname = registration.secondSurname.trim();
  return {
    documentType: registration.documentType,
    documentCountry:
      registration.documentType === 'PASSPORT'
        ? registration.documentCountry.trim().toUpperCase()
        : 'ES',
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

// Today as an ISO date in the visitor's time zone, the form a date input gives
function today(): string {
  return formatDate(Date.now(), 'yyyy-MM-dd', 'en-US');
}

// The latest birth date of someone who is 18 today
function adultBorn(): string {
  const now = new Date();
  const born = new Date(now.getFullYear() - 18, now.getMonth(), now.getDate());
  return formatDate(born, 'yyyy-MM-dd', 'en-US');
}
