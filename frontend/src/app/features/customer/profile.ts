import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, linkedSignal, signal } from '@angular/core';
import {
  email,
  form,
  FormField,
  FormRoot,
  maxLength,
  TreeValidationResult,
  ValidationError,
} from '@angular/forms/signals';
import { MatButton } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIcon } from '@angular/material/icon';
import { MatError, MatFormField, MatInput, MatLabel } from '@angular/material/input';
import { MatProgressBar } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Router } from '@angular/router';
import { Session } from '../../core/auth/session';
import { problemMessage, problemOf } from '../../core/problem-detail';
import { ConfirmData, ConfirmDialog } from '../../shared/confirm-dialog';
import { atMost } from '../../shared/form-messages';
import { LoadError } from '../../shared/load-error';
import { contactPatch } from './contact-patch';
import { CustomerApi } from './customer-api';
import { filledIn } from './filled-in';
import { ContactDetails, CustomerDetail } from './models';

const CHANGED_MEANWHILE = $localize`:@@profile.changedMeanwhile:Your profile changed meanwhile; it has been loaded again`;
const PROFILE_CLOSED = $localize`:@@profile.closed:Your customer profile is closed.`;

// /profile: the customer's own record. The personal data is shown and cannot be changed here; the
// contact details are a form that sends a JSON Patch, and the profile can be closed
@Component({
  selector: 'iv-profile',
  imports: [
    DatePipe,
    FormField,
    FormRoot,
    LoadError,
    MatButton,
    MatError,
    MatFormField,
    MatIcon,
    MatInput,
    MatLabel,
    MatProgressBar,
  ],
  templateUrl: './profile.html',
  styleUrl: './profile.scss',
})
export class Profile {
  private readonly api = inject(CustomerApi);
  private readonly session = inject(Session);
  private readonly router = inject(Router);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);

  private readonly id = computed(() => this.session.claims()?.sub);
  protected readonly customer = this.api.customer(this.id);
  // The last record read: it stays when a later read fails, so the page and what the customer typed
  // are not thrown away for an error that retrying may clear
  protected readonly detail = linkedSignal<CustomerDetail | undefined, CustomerDetail | undefined>({
    source: () => (this.customer.hasValue() ? this.customer.value() : undefined),
    computation: (read, previous) => read ?? previous?.value,
  });
  // The first name and the surnames; the second surname is missing for some customers
  protected readonly fullName = computed(() => {
    const detail = this.detail();
    return detail === undefined
      ? ''
      : [detail.firstName, detail.firstSurname, detail.secondSurname].filter(Boolean).join(' ');
  });

  // The document by the name on it: DNI and NIE as they are, a passport in the language of the app
  protected readonly documentName = computed(() => {
    const type = this.detail()?.documentType;
    return type === 'PASSPORT' ? $localize`:@@document.passport:Passport` : type;
  });

  // What the form holds: the contact details of the record, and again each time the record is read,
  // so after a save or a conflict it shows what the API has
  private readonly contact = linkedSignal<CustomerDetail | undefined, ContactDetails>({
    source: this.detail,
    computation: (detail) => ({
      email: detail?.email ?? '',
      phone: detail?.phone ?? '',
      address: detail?.address ?? '',
    }),
  });
  protected readonly contactForm = form(
    this.contact,
    (path) => {
      filledIn(path.email, $localize`:@@form.email.required:Enter your email.`);
      email(path.email, {
        message: $localize`:@@form.email.invalid:Enter an email such as ana@example.com.`,
      });
      maxLength(path.email, 320, { message: atMost(320) });
      filledIn(path.phone, $localize`:@@form.phone.required:Enter your phone number.`);
      maxLength(path.phone, 50, { message: atMost(50) });
      filledIn(path.address, $localize`:@@form.address.required:Enter your address.`);
      maxLength(path.address, 100, { message: atMost(100) });
    },
    { submission: { action: () => this.save() } },
  );

  protected readonly saving = signal(false);
  // The refusal of the last save that is not about one field
  protected readonly problem = signal('');
  // What the customer typed that differs from the record: nothing to save without it
  protected readonly changed = computed(() => {
    const detail = this.detail();
    return detail !== undefined && contactPatch(detail, this.contact()).length > 0;
  });

  protected readonly closing = signal(false);
  protected readonly closeProblem = signal('');

  private async save(): Promise<TreeValidationResult> {
    const detail = this.detail();
    const id = this.id();
    // While the record is read again the form still has the old baseline: a save now would test against
    // the old values and get a false conflict
    if (detail === undefined || id === undefined || this.saving() || this.customer.isLoading()) {
      return undefined;
    }
    const operations = contactPatch(detail, this.contact());
    if (operations.length === 0) {
      return undefined;
    }
    this.problem.set('');
    this.saving.set(true);
    try {
      await this.api.patch(id, operations);
    } catch (error) {
      return this.refused(error, operations.some((each) => each.path === '/email'));
    } finally {
      this.saving.set(false);
    }
    // The API stores the email trimmed and in lower case, and the session shows it from now on
    const newEmail = operations.find((each) => each.op === 'replace' && each.path === '/email');
    if (newEmail !== undefined) {
      this.session.setEmail(newEmail.value.toLowerCase());
    }
    this.customer.reload();
    this.snackBar.open(
      $localize`:@@profile.saved:Profile saved`,
      $localize`:@@action.dismiss:Dismiss`,
      { duration: 8000 },
    );
    return undefined;
  }

  // A 409 says one of four things, told apart by its detail: the email belongs to someone else, or
  // the database refused a duplicate that another request got in first (both about the email field,
  // when an email was sent), a test operation failed because the record changed (read it again), or
  // the customer is closed. Anything else shows the detail, and a 422 also names its fields. Whatever
  // is about the email gets the focus, as on the register page
  private refused(error: unknown, emailSent: boolean): TreeValidationResult {
    const detail = problemOf(error)?.detail ?? '';
    if (error instanceof HttpErrorResponse && error.status === 409) {
      const taken =
        /already exists/i.test(detail) ||
        (emailSent && /conflicts with the data already stored/i.test(detail));
      if (taken) {
        this.contactForm.email().focusBoundControl();
        return { kind: 'server', message: detail, fieldTree: this.contactForm.email };
      }
      if (/not the expected one|nothing to patch/i.test(detail)) {
        this.problem.set(CHANGED_MEANWHILE);
        this.customer.reload();
        return undefined;
      }
    }
    this.problem.set(problemMessage(error));
    const errors = Object.entries(problemOf(error)?.errors ?? {});
    const named = errors.filter(
      ([name]) => name === 'email' || name === 'phone' || name === 'address',
    );
    if (named.some(([name]) => name === 'email')) {
      this.contactForm.email().focusBoundControl();
    }
    return named.map(([name, message]): ValidationError.WithOptionalFieldTree => ({
      kind: 'server',
      message,
      fieldTree: this.contactForm[name as keyof ContactDetails],
    }));
  }

  protected askToClose(): void {
    this.dialog
      .open<ConfirmDialog, ConfirmData, boolean>(ConfirmDialog, {
        data: {
          title: $localize`:@@profile.close.title:Close your customer profile?`,
          message: $localize`:@@profile.close.message:Every account of yours must be closed first. Closing the profile cannot be undone: you will be logged out and will no longer be able to log in.`,
          confirm: $localize`:@@profile.close.confirm:Close my profile`,
        },
        width: '28rem',
      })
      .afterClosed()
      .subscribe((confirmed) => {
        if (confirmed) {
          void this.close();
        }
      });
  }

  private async close(): Promise<void> {
    const id = this.id();
    if (id === undefined || this.closing()) {
      return;
    }
    this.closeProblem.set('');
    this.closing.set(true);
    try {
      await this.api.close(id);
    } catch (error) {
      this.closeProblem.set(problemMessage(error));
      this.closing.set(false);
      return;
    }
    // The customer is closed: the session goes with it, and the login page says why
    await this.session.logout();
    const warning = this.session.notice();
    this.session.leaveNotice(warning ? `${PROFILE_CLOSED} ${warning}` : PROFILE_CLOSED);
    await this.router.navigateByUrl('/login');
  }
}
