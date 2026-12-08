import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { logInAs } from '../testing/log-in';
import { routes } from './app.routes';

function heading(harness: RouterTestingHarness): string | undefined {
  return harness.fixture.nativeElement.querySelector('h1')?.textContent?.trim();
}

function mainNavigation(harness: RouterTestingHarness): Element | null {
  return harness.fixture.nativeElement.querySelector('nav[aria-label="Main"]');
}

describe('app routes', () => {
  let harness: RouterTestingHarness;

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [provideRouter(routes), provideHttpClient(), provideHttpClientTesting()],
    });
    harness = await RouterTestingHarness.create();
  });

  describe('for a logged-in customer', () => {
    beforeEach(() => logInAs(['CUSTOMER']));

    it('opens the accounts at the root of the app', async () => {
      await harness.navigateByUrl('/');

      expect(TestBed.inject(Router).url).toBe('/accounts');
      expect(heading(harness)).toBe('Accounts');
    });

    it.each([
      ['/accounts', 'Accounts'],
      ['/cards', 'Cards'],
      ['/transactions', 'Transactions'],
      ['/exchange', 'Exchange'],
      ['/profile', 'Profile'],
    ])('loads the page of %s inside the shell', async (url, title) => {
      await harness.navigateByUrl(url);

      expect(heading(harness)).toBe(title);
      expect(mainNavigation(harness)).not.toBeNull();
    });

    it('opens the page of one account under the accounts', async () => {
      await harness.navigateByUrl('/accounts/ES8099990001450000000001');

      expect(TestBed.inject(Router).url).toBe('/accounts/ES8099990001450000000001');
      expect(mainNavigation(harness)).not.toBeNull();
    });

    it.each([
      ['/cards', 'Cards'],
      ['/transactions', 'Transactions'],
    ])('opens %s inside the shell', async (address, title) => {
      await harness.navigateByUrl(address);

      expect(TestBed.inject(Router).url).toBe(address);
      expect(heading(harness)).toBe(title);
      expect(mainNavigation(harness)).not.toBeNull();
    });

    it('opens a new transfer inside the shell', async () => {
      await harness.navigateByUrl('/transfers/new?from=ES8099990001450000000001');

      expect(TestBed.inject(Router).url).toBe('/transfers/new?from=ES8099990001450000000001');
      expect(heading(harness)).toBe('New transfer');
      expect(mainNavigation(harness)).not.toBeNull();
    });

    it('sends an unknown address back to the accounts', async () => {
      await harness.navigateByUrl('/no-such-page');

      expect(TestBed.inject(Router).url).toBe('/accounts');
    });

    it('has no audit log: /audit-log goes back to the accounts', async () => {
      await harness.navigateByUrl('/audit-log');

      expect(TestBed.inject(Router).url).toBe('/accounts');
      expect(heading(harness)).toBe('Accounts');
    });

    it('has no notifications page: the bell in the top bar lists them', async () => {
      await harness.navigateByUrl('/notifications');

      expect(TestBed.inject(Router).url).toBe('/accounts');
    });

    it.each(['/login', '/register'])('keeps %s away while the session is open', async (url) => {
      await harness.navigateByUrl(url);

      expect(TestBed.inject(Router).url).toBe('/accounts');
      expect(heading(harness)).toBe('Accounts');
    });
  });

  describe('for the administrator', () => {
    beforeEach(() => logInAs(['ADMIN']));

    it('has no profile of its own: /profile goes back to the accounts', async () => {
      await harness.navigateByUrl('/profile');

      expect(TestBed.inject(Router).url).toBe('/accounts');
    });

    // These pages read the accounts of the customer logged in: the administrator has none
    it.each(['/cards', '/transactions', '/transfers/new'])(
      'has no %s of its own: it goes back to the accounts',
      async (address) => {
        await harness.navigateByUrl(address);

        expect(TestBed.inject(Router).url).toBe('/accounts');
      },
    );

    it('reads the audit log inside the shell', async () => {
      await harness.navigateByUrl('/audit-log');

      expect(TestBed.inject(Router).url).toBe('/audit-log');
      expect(heading(harness)).toBe('Audit log');
      expect(mainNavigation(harness)).not.toBeNull();
    });
  });

  describe('for a visitor who is not logged in', () => {
    it.each(['/accounts', '/profile', '/no-such-page'])(
      'sends %s to the login page',
      async (url) => {
        await harness.navigateByUrl(url);

        expect(TestBed.inject(Router).url).toBe('/login');
      },
    );

    it('shows the landing page at the root of the app', async () => {
      await harness.navigateByUrl('/');

      expect(TestBed.inject(Router).url).toBe('/');
      expect(heading(harness)).toBe('Money that holds its ground.');
      expect(mainNavigation(harness)).toBeNull();
    });

    it.each([
      ['/login', 'Log in'],
      ['/register', 'Open your IronVault account'],
    ])('shows %s without the navigation', async (url, title) => {
      await harness.navigateByUrl(url);

      expect(TestBed.inject(Router).url).toBe(url);
      expect(heading(harness)).toBe(title);
      expect(mainNavigation(harness)).toBeNull();
    });
  });
});
