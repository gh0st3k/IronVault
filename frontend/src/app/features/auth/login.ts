import { Component, inject, signal } from '@angular/core';
import { form, FormField, FormRoot, required } from '@angular/forms/signals';
import { MatButton } from '@angular/material/button';
import { MatIcon } from '@angular/material/icon';
import { MatError, MatFormField, MatInput, MatLabel } from '@angular/material/input';
import { Router } from '@angular/router';
import { Session } from '../../core/auth/session';
import { problemMessage } from '../../core/problem-detail';
import { Brand } from '../../shared/brand';

@Component({
  selector: 'iv-login',
  imports: [Brand, FormField, FormRoot, MatButton, MatError, MatFormField, MatIcon, MatInput, MatLabel],
  templateUrl: './login.html',
  styleUrl: './login.scss',
})
export class Login {
  private readonly session = inject(Session);
  private readonly router = inject(Router);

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
      required(path.email, { message: 'Enter your email.' });
      required(path.password, { message: 'Enter your password.' });
    },
    { submission: { action: () => this.logIn() } },
  );

  private async logIn(): Promise<undefined> {
    this.problem.set('');
    try {
      await this.session.login(this.credentials());
    } catch (error) {
      this.problem.set(problemMessage(error));
      return undefined;
    }
    await this.router.navigateByUrl('/');
    return undefined;
  }
}
