import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  provideHttpClientTesting,
  TestRequest,
} from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { fakeJwt } from '../../../testing/fake-jwt';
import { logInAs } from '../../../testing/log-in';
import { adminGuard, customerGuard, guestGuard, loggedInGuard, visitorGuard } from './guards';
import { Session } from './session';

@Component({ template: '' })
class Blank {}

@Component({ template: '<h1>Landing</h1>' })
class Landing {}

describe('guards', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'login', canMatch: [guestGuard], component: Blank },
          { path: 'admin', canMatch: [adminGuard], component: Blank },
          { path: 'mine', canMatch: [customerGuard], component: Blank },
          { path: '', canMatch: [loggedInGuard], children: [{ path: '**', component: Blank }] },
        ]),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
  });

  afterEach(() => vi.useRealTimers());

  async function landingOf(url: string): Promise<string> {
    await RouterTestingHarness.create(url);
    return TestBed.inject(Router).url;
  }

  // Moves the clock to the expiry time of the tokens that logInAs hands out
  function letTheTokenExpire(): void {
    vi.setSystemTime(1_900_000_000 * 1000);
  }

  // Opens url while the guard asks for a new token, and gives it the answer of the API
  async function landingAfterRefresh(
    url: string,
    answer: (refresh: TestRequest) => void,
  ): Promise<string> {
    const opened = RouterTestingHarness.create(url);
    await new Promise((resolve) => setTimeout(resolve));
    answer(TestBed.inject(HttpTestingController).expectOne('/api/auth/refresh'));
    await opened;
    return TestBed.inject(Router).url;
  }

  function sessionEnded(refresh: TestRequest): void {
    refresh.flush(
      { title: 'Session ended', status: 401, detail: 'Log in again' },
      { status: 401, statusText: 'Unauthorized' },
    );
  }

  describe('loggedInGuard', () => {
    it('sends an anonymous user to the login page', async () => {
      expect(await landingOf('/accounts')).toBe('/login');
    });

    it('lets a logged-in user in', async () => {
      await logInAs(['CUSTOMER']);

      expect(await landingOf('/accounts')).toBe('/accounts');
    });

    it('renews an expired token with the refresh cookie and lets the user in', async () => {
      await logInAs(['CUSTOMER']);
      letTheTokenExpire();
      const renewed = fakeJwt({ sub: '42', roles: ['CUSTOMER'], exp: 1_900_000_900 });

      const landing = await landingAfterRefresh('/accounts', (refresh) =>
        refresh.flush({ accessToken: renewed, tokenType: 'Bearer', expiresIn: 900 }),
      );

      expect(landing).toBe('/accounts');
      expect(TestBed.inject(Session).token()).toBe(renewed);
    });

    it('leaves the user logged out, with no notice, when they log out while the token is renewed', async () => {
      await logInAs(['CUSTOMER']);
      letTheTokenExpire();
      const session = TestBed.inject(Session);
      const backend = TestBed.inject(HttpTestingController);

      const opened = RouterTestingHarness.create('/accounts');
      await new Promise((resolve) => setTimeout(resolve));
      const refresh = backend.expectOne('/api/auth/refresh');
      const loggedOut = session.logout();
      backend.expectOne('/api/auth/logout').flush(null, { status: 204, statusText: 'No Content' });
      await loggedOut;
      refresh.flush({
        accessToken: fakeJwt({ sub: '42', roles: ['CUSTOMER'], exp: 1_900_000_900 }),
        tokenType: 'Bearer',
        expiresIn: 900,
      });
      await opened;

      expect(TestBed.inject(Router).url).toBe('/login');
      expect(session.loggedIn()).toBe(false);
      expect(session.notice()).toBeNull();
    });

    it('keeps an expired session when the API cannot be reached to renew it', async () => {
      await logInAs(['CUSTOMER']);
      letTheTokenExpire();

      const landing = await landingAfterRefresh('/accounts', (refresh) =>
        refresh.error(new ProgressEvent('error')),
      );

      expect(landing).toBe('/accounts');
      expect(TestBed.inject(Session).loggedIn()).toBe(true);
      expect(TestBed.inject(Session).notice()).toBeNull();
    });

    it('ends an expired session that cannot be renewed and sends the user to the login page', async () => {
      await logInAs(['CUSTOMER']);
      letTheTokenExpire();

      expect(await landingAfterRefresh('/accounts', sessionEnded)).toBe('/login');
      const session = TestBed.inject(Session);
      expect(session.loggedIn()).toBe(false);
      expect(session.notice()).toBe('Your session has ended. Log in again.');
    });
  });

  describe('customerGuard', () => {
    it('lets a customer in', async () => {
      await logInAs(['CUSTOMER']);

      expect(await landingOf('/mine')).toBe('/mine');
    });

    it('sends the administrator back to the home page', async () => {
      await logInAs(['ADMIN']);

      expect(await landingOf('/mine')).toBe('/');
    });

    it('sends an anonymous user to the login page', async () => {
      expect(await landingOf('/mine')).toBe('/login');
    });

    it('sends a customer whose token has expired to the login page', async () => {
      await logInAs(['CUSTOMER']);
      letTheTokenExpire();

      expect(await landingAfterRefresh('/mine', sessionEnded)).toBe('/login');
    });
  });

  describe('adminGuard', () => {
    it('lets the administrator in', async () => {
      await logInAs(['ADMIN']);

      expect(await landingOf('/admin')).toBe('/admin');
    });

    it('sends a customer back to the home page', async () => {
      await logInAs(['CUSTOMER']);

      expect(await landingOf('/admin')).toBe('/');
    });

    it('sends an anonymous user to the login page', async () => {
      expect(await landingOf('/admin')).toBe('/login');
    });

    it('sends an administrator whose token has expired to the login page', async () => {
      await logInAs(['ADMIN']);
      letTheTokenExpire();

      expect(await landingAfterRefresh('/admin', sessionEnded)).toBe('/login');
      expect(TestBed.inject(Session).loggedIn()).toBe(false);
    });
  });

  describe('visitorGuard', () => {
    // The routes of the app for "/": the landing for visitors, the shell with the redirect for the rest
    beforeEach(() =>
      TestBed.inject(Router).resetConfig([
        { path: '', pathMatch: 'full', canMatch: [visitorGuard], component: Landing },
        {
          path: '',
          canMatch: [loggedInGuard],
          children: [
            { path: '', pathMatch: 'full', redirectTo: 'accounts' },
            { path: 'accounts', component: Blank },
          ],
        },
        { path: 'login', component: Blank },
      ]),
    );

    it('shows the landing page to someone who is not logged in', async () => {
      const harness = await RouterTestingHarness.create('/');

      expect(TestBed.inject(Router).url).toBe('/');
      expect(harness.routeNativeElement?.textContent).toBe('Landing');
    });

    it('lets a logged-in user fall through to the accounts', async () => {
      await logInAs(['CUSTOMER']);

      expect(await landingOf('/')).toBe('/accounts');
    });

    it('shows the landing page to someone whose token has expired', async () => {
      await logInAs(['CUSTOMER']);
      letTheTokenExpire();

      expect(await landingAfterRefresh('/', sessionEnded)).toBe('/');
      expect(TestBed.inject(Session).loggedIn()).toBe(false);
    });
  });

  describe('guestGuard', () => {
    it('shows the login page to someone who is not logged in', async () => {
      expect(await landingOf('/login')).toBe('/login');
    });

    it('sends a logged-in user from the login page to the home page', async () => {
      await logInAs(['CUSTOMER']);

      expect(await landingOf('/login')).toBe('/');
    });

    it('shows the login page to someone whose token has expired', async () => {
      await logInAs(['CUSTOMER']);
      letTheTokenExpire();

      expect(await landingAfterRefresh('/login', sessionEnded)).toBe('/login');
      expect(TestBed.inject(Session).loggedIn()).toBe(false);
    });
  });
});
