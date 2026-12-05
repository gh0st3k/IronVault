import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { routes } from './app.routes';

function heading(harness: RouterTestingHarness): string | undefined {
  return harness.fixture.nativeElement.querySelector('h1')?.textContent?.trim();
}

describe('app routes', () => {
  let harness: RouterTestingHarness;

  beforeEach(async () => {
    TestBed.configureTestingModule({ providers: [provideRouter(routes)] });
    harness = await RouterTestingHarness.create();
  });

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
    ['/notifications', 'Notifications'],
    ['/customers', 'Profile'],
  ])('loads the page of %s inside the shell', async (url, title) => {
    await harness.navigateByUrl(url);

    expect(heading(harness)).toBe(title);
    expect(harness.fixture.nativeElement.querySelector('nav[aria-label="Main"]')).not.toBeNull();
  });

  it('shows the login page without the navigation', async () => {
    await harness.navigateByUrl('/login');

    expect(heading(harness)).toBe('Log in');
    expect(harness.fixture.nativeElement.querySelector('nav[aria-label="Main"]')).toBeNull();
  });

  it('sends an unknown address back to the accounts', async () => {
    await harness.navigateByUrl('/no-such-page');

    expect(TestBed.inject(Router).url).toBe('/accounts');
  });
});
