import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { HarnessLoader } from '@angular/cdk/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatButtonHarness } from '@angular/material/button/testing';
import { MatFormFieldHarness } from '@angular/material/form-field/testing';
import { MatInputHarness } from '@angular/material/input/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { fakeJwt } from '../../../testing/fake-jwt';
import { Session } from '../../core/auth/session';
import { Login } from './login';

@Component({ template: '<h1>Home</h1>' })
class Home {}

describe('Login', () => {
  let harness: RouterTestingHarness;
  let loader: HarnessLoader;
  let backend: HttpTestingController;

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'login', component: Login },
          { path: '', component: Home },
          { path: '**', component: Home },
        ]),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  async function openLoginPage(url = '/login'): Promise<void> {
    harness = await RouterTestingHarness.create(url);
    loader = TestbedHarnessEnvironment.loader(harness.fixture);
  }

  async function fillIn(email: string, password: string): Promise<void> {
    await (await loader.getHarness(MatInputHarness.with({ selector: '[type="email"]' }))).setValue(email);
    await (await loader.getHarness(MatInputHarness.with({ selector: '[type="password"]' }))).setValue(password);
  }

  async function pressLogIn(): Promise<void> {
    await (await loader.getHarness(MatButtonHarness.with({ text: 'Log in' }))).click();
  }

  function page(): HTMLElement {
    return harness.fixture.nativeElement;
  }

  // The answer to the login request resolves a promise chain (session, then router); one macrotask
  // lets that chain run, and whenStable then waits for the navigation and the rendering it starts
  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await harness.fixture.whenStable();
  }

  it('leads a visitor without an account to the register page', async () => {
    await openLoginPage();

    expect(page().querySelector('a[href="/register"]')?.textContent).toContain('Create one');
  });

  it('logs in with the email and password and opens the home page', async () => {
    await openLoginPage();
    await fillIn('admin@ironvault.example', 'development-only-admin-password');

    await pressLogIn();
    const request = backend.expectOne('/api/auth/login');
    expect(request.request.body).toEqual({
      email: 'admin@ironvault.example',
      password: 'development-only-admin-password',
    });
    request.flush({
      accessToken: fakeJwt({ sub: 'admin', roles: ['ADMIN'], exp: 1_900_000_000 }),
      tokenType: 'Bearer',
      expiresIn: 900,
    });
    await settle();

    expect(TestBed.inject(Session).loggedIn()).toBe(true);
    expect(TestBed.inject(Router).url).toBe('/');
  });

  async function logInAsAna(): Promise<void> {
    await fillIn('ana@example.com', 'a-long-password');
    await pressLogIn();
    backend.expectOne('/api/auth/login').flush({
      accessToken: fakeJwt({ sub: '42', roles: ['CUSTOMER'], exp: 1_900_000_000 }),
      tokenType: 'Bearer',
      expiresIn: 900,
    });
    await settle();
  }

  it('goes back to the page where the session ended', async () => {
    await openLoginPage(`/login?returnUrl=${encodeURIComponent('/cards?status=ACTIVE')}`);

    await logInAsAna();

    expect(TestBed.inject(Router).url).toBe('/cards?status=ACTIVE');
  });

  it.each(['https://evil.example/login', '//evil.example', '/\\evil.example', 'javascript:alert(1)'])(
    'ignores a return address that could leave the app (%s)',
    async (returnUrl) => {
      await openLoginPage(`/login?returnUrl=${encodeURIComponent(returnUrl)}`);

      await logInAsAna();

      expect(TestBed.inject(Router).url).toBe('/');
    },
  );

  it('shows the detail of the problem the API answers when the login fails', async () => {
    await openLoginPage();
    await fillIn('ana@example.com', 'wrong-password');

    await pressLogIn();
    backend
      .expectOne('/api/auth/login')
      .flush(
        { title: 'Authentication failed', status: 401, detail: 'Invalid email or password' },
        { status: 401, statusText: 'Unauthorized', headers: { 'Content-Type': 'application/problem+json' } },
      );
    await settle();

    expect(page().querySelector('[role="alert"]')?.textContent).toContain('Invalid email or password');
    expect(TestBed.inject(Session).loggedIn()).toBe(false);
    expect(TestBed.inject(Router).url).toBe('/login');
  });

  it('asks for both fields before calling the API', async () => {
    await openLoginPage();

    await pressLogIn();

    backend.expectNone('/api/auth/login');
    const fields = await loader.getAllHarnesses(MatFormFieldHarness);
    const errors = await Promise.all(fields.map((field) => field.getTextErrors()));
    expect(errors).toEqual([['Enter your email.'], ['Enter your password.']]);
    expect(document.activeElement).toBe(page().querySelector('[type="email"]'));
  });

  it('moves the focus to the password when only the password is missing', async () => {
    await openLoginPage();
    await (await loader.getHarness(MatInputHarness.with({ selector: '[type="email"]' }))).setValue(
      'ana@example.com',
    );

    await pressLogIn();

    backend.expectNone('/api/auth/login');
    expect(document.activeElement).toBe(page().querySelector('[type="password"]'));
  });

  it('says it is logging in while the API answers, and keeps the button reachable', async () => {
    await openLoginPage();
    await fillIn('ana@example.com', 'a-long-password');

    await pressLogIn();

    const button = page().querySelector<HTMLButtonElement>('button[type="submit"]')!;
    expect(button.textContent?.trim()).toBe('Logging in');
    expect(button.getAttribute('aria-disabled')).toBe('true');
    expect(button.disabled).toBe(false);
    backend
      .expectOne('/api/auth/login')
      .flush(
        { title: 'Authentication failed', status: 401, detail: 'Invalid email or password' },
        { status: 401, statusText: 'Unauthorized' },
      );
    await settle();
    expect(button.textContent?.trim()).toBe('Log in');
    expect(button.hasAttribute('aria-disabled')).toBe(false);
  });

  it('explains that the session ended when the API sent the user back here', async () => {
    TestBed.inject(Session).expire();

    await openLoginPage();

    expect(page().querySelector('[role="status"]')?.textContent).toContain(
      'Your session has ended. Log in again.',
    );
  });

  it('labels each field for screen readers and password managers', async () => {
    await openLoginPage();

    const fields = await loader.getAllHarnesses(MatFormFieldHarness);
    expect(await Promise.all(fields.map((field) => field.getLabel()))).toEqual(['Email', 'Password']);
    expect(page().querySelector('[type="email"]')?.getAttribute('autocomplete')).toBe('username');
    expect(page().querySelector('[type="password"]')?.getAttribute('autocomplete')).toBe(
      'current-password',
    );
  });
});
