import { Component, inject, signal } from '@angular/core';
import { form, FormField, FormRoot, required } from '@angular/forms/signals';
import { MatButton } from '@angular/material/button';
import { MatIcon } from '@angular/material/icon';
import { MatError, MatFormField, MatInput, MatLabel } from '@angular/material/input';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Session } from '../../core/auth/session';
import { problemMessage } from '../../core/problem-detail';
import { GuestFrame } from '../../shared/guest-frame';
import { PasswordField } from '../../shared/password-field';

@Component({
  selector: 'iv-login',
  imports: [
    FormField,
    FormRoot,
    GuestFrame,
    MatButton,
    MatError,
    MatFormField,
    MatIcon,
    MatInput,
    MatLabel,
    PasswordField,
    RouterLink,
  ],
  templateUrl: './login.html',
  styleUrl: './login.scss',
})
export class Login {
  private readonly session = inject(Session);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  // Why the user is here again, when the API ended the session
  protected readonly notice = this.session.notice;
  // The detail of the API's problem when the last attempt failed; empty when there is nothing to say
  protected readonly problem = signal('');

  private readonly credentials = signal({ email: '', password: '' });

  // Only "is it filled in": the API decides what a valid email or password is, and answers a wrong one
  // with the same message for every cause, so the page cannot tell which emails exist either
  protected readonly loginForm = form(
    this.credentials,
    (path) => {
      required(path.email, { message: $localize`:@@form.email.required:Enter your email.` });
      required(path.password, {
        message: $localize`:@@login.password.required:Enter your password.`,
      });
    },
    {
      submission: {
        action: () => this.logIn(),
        // The first field to fill in gets the focus, so the person types there at once
        onInvalid: (field) => field().errorSummary()[0]?.fieldTree().focusBoundControl(),
      },
    },
  );

  private async logIn(): Promise<undefined> {
    this.problem.set('');
    try {
      await this.session.login(this.credentials());
    } catch (error) {
      this.problem.set(problemMessage(error));
      return undefined;
    }
    await this.router.navigateByUrl(
      returnUrlOf(this.route.snapshot.queryParamMap.get('returnUrl')),
    );
    return undefined;
  }
}

// Where to go after logging in: back to the page where the session ended, when the app sent the user
// here with returnUrl. Anyone can craft a link with that parameter, so only a path inside this app is
// accepted; anything that could name another site (a scheme, //host or /\host) means the home page
function returnUrlOf(value: string | null): string {
  if (value?.startsWith('/') && !value.startsWith('//') && !value.startsWith('/\\')) {
    return value;
  }
  return '/';
}
