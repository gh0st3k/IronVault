import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { logInAs } from '../../../testing/log-in';
import { adminGuard, guestGuard, loggedInGuard } from './guards';
import { Session } from './session';

@Component({ template: '' })
class Blank {}

describe('guards', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'login', canMatch: [guestGuard], component: Blank },
          { path: 'admin', canMatch: [adminGuard], component: Blank },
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

  describe('loggedInGuard', () => {
    it('sends an anonymous user to the login page', async () => {
      expect(await landingOf('/accounts')).toBe('/login');
    });

    it('lets a logged-in user in', async () => {
      await logInAs(['CUSTOMER']);

      expect(await landingOf('/accounts')).toBe('/accounts');
    });

    it('ends an expired session and sends the user to the login page', async () => {
      await logInAs(['CUSTOMER']);
      letTheTokenExpire();

      expect(await landingOf('/accounts')).toBe('/login');
      const session = TestBed.inject(Session);
      expect(session.loggedIn()).toBe(false);
      expect(session.notice()).toBe('Your session has ended. Log in again.');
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

      expect(await landingOf('/admin')).toBe('/login');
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

      expect(await landingOf('/login')).toBe('/login');
      expect(TestBed.inject(Session).loggedIn()).toBe(false);
    });
  });
});
