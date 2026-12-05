import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatMenuHarness } from '@angular/material/menu/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { fakeJwt } from '../../../testing/fake-jwt';
import { logInAs } from '../../../testing/log-in';
import { Session } from '../auth/session';
import { UserMenu } from './user-menu';

@Component({ imports: [UserMenu], template: '<iv-user-menu />' })
class TopBar {}

describe('UserMenu', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: '', component: TopBar },
          { path: 'login', component: TopBar },
        ]),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
  });

  // beforeOpening answers requests the page sends when it shows: harnesses wait for a stable app, which
  // never comes while one is pending
  async function openMenu(
    beforeOpening?: () => void,
  ): Promise<{ menu: MatMenuHarness; harness: RouterTestingHarness }> {
    const harness = await RouterTestingHarness.create('/');
    if (beforeOpening) {
      await new Promise((resolve) => setTimeout(resolve));
      TestBed.tick();
      beforeOpening();
      await new Promise((resolve) => setTimeout(resolve));
    }
    const loader = TestbedHarnessEnvironment.loader(harness.fixture);
    const menu = await loader.getHarness(MatMenuHarness.with({ selector: '[aria-label="User menu"]' }));
    await menu.open();
    return { menu, harness };
  }

  // The text of an item also holds the name of its icon, which is hidden from screen readers
  async function itemTexts(menu: MatMenuHarness): Promise<string[]> {
    const items = await menu.getItems();
    return Promise.all(items.map((item) => item.getText()));
  }

  // The logout answer reaches the menu through a promise; a macrotask lets it start the navigation
  async function loggedOut(harness: RouterTestingHarness): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await harness.fixture.whenStable();
  }

  function menuPanelText(): string {
    return document.querySelector('.mat-mdc-menu-panel')?.textContent ?? '';
  }

  it('opens from a labelled button in the top bar', async () => {
    const { menu } = await openMenu();

    expect(await menu.isOpen()).toBe(true);
  });

  it('offers to log in while nobody is logged in', async () => {
    const { menu } = await openMenu();

    const items = await menu.getItems();

    expect(await itemTexts(menu)).toEqual([expect.stringMatching(/Log in$/)]);
    expect(await (await items[0].host()).getAttribute('href')).toBe('/login');
  });

  it('shows who is logged in and the way out', async () => {
    await logInAs(['CUSTOMER'], 'ana@example.com');

    const { menu } = await openMenu();

    expect(menuPanelText()).toContain('ana@example.com');
    expect(menuPanelText()).toContain('Customer');
    expect(await itemTexts(menu)).toEqual([
      expect.stringMatching(/Profile$/),
      expect.stringMatching(/Log out$/),
    ]);
  });

  it('links a customer to their profile', async () => {
    await logInAs(['CUSTOMER']);

    const { menu } = await openMenu();

    const [profile] = await menu.getItems({ text: /Profile$/ });
    expect(await (await profile.host()).getAttribute('href')).toBe('/profile');
  });

  it('offers the administrator no profile, which they do not have', async () => {
    await logInAs(['ADMIN']);

    const { menu } = await openMenu();

    expect(await itemTexts(menu)).toEqual([expect.stringMatching(/Log out$/)]);
  });

  it('names the administrator as such', async () => {
    await logInAs(['ADMIN'], 'admin@ironvault.example');

    await openMenu();

    expect(menuPanelText()).toContain('admin@ironvault.example');
    expect(menuPanelText()).toContain('Administrator');
  });

  // A reload brings the session back from the refresh cookie, and the token does not carry the email
  function restoreSession(roles: string[], sub: string): Promise<boolean> {
    const restored = TestBed.inject(Session).refresh();
    TestBed.inject(HttpTestingController)
      .expectOne('/api/auth/refresh')
      .flush({
        accessToken: fakeJwt({ sub, roles, exp: 1_900_000_000 }),
        tokenType: 'Bearer',
        expiresIn: 900,
      });
    return restored;
  }

  it('reads the email of a customer from the API after a reload', async () => {
    await restoreSession(['CUSTOMER'], '42');
    await openMenu(() =>
      TestBed.inject(HttpTestingController)
        .expectOne('/api/customers/42')
        .flush({ id: 42, email: 'ana@example.com', firstName: 'Ana', closedAt: null }),
    );

    expect(document.querySelector('.who__email')?.textContent).toBe('ana@example.com');
    expect(document.querySelector('.who__role')?.textContent).toBe('Customer');
  });

  it('shows only the role after a reload when the API cannot say the email', async () => {
    await restoreSession(['CUSTOMER'], '42');
    await openMenu(() =>
      TestBed.inject(HttpTestingController)
        .expectOne('/api/customers/42')
        .flush({ title: 'Server error', status: 500 }, { status: 500, statusText: 'Server Error' }),
    );

    expect(document.querySelector('.who__email')).toBeNull();
    expect(document.querySelector('.who__role')?.textContent).toBe('Customer');
  });

  it('asks for no email after a reload for the administrator, who has no customer record', async () => {
    await restoreSession(['ADMIN'], 'admin');

    await openMenu();

    TestBed.inject(HttpTestingController).expectNone('/api/customers/admin');
    expect(document.querySelector('.who__email')).toBeNull();
    expect(document.querySelector('.who__role')?.textContent).toBe('Administrator');
  });

  it('does not ask for the email while the session knows it', async () => {
    await logInAs(['CUSTOMER'], 'ana@example.com');

    await openMenu();

    TestBed.inject(HttpTestingController).expectNone('/api/customers/42');
  });

  it('logs out on the API and goes to the login page', async () => {
    await logInAs(['CUSTOMER']);
    const { menu, harness } = await openMenu();

    await menu.clickItem({ text: /Log out$/ });
    TestBed.inject(HttpTestingController)
      .expectOne('/api/auth/logout')
      .flush(null, { status: 204, statusText: 'No Content' });
    await loggedOut(harness);

    expect(TestBed.inject(Session).loggedIn()).toBe(false);
    expect(TestBed.inject(Router).url).toBe('/login');
  });

  it('sends one logout request when Log out is clicked twice', async () => {
    await logInAs(['CUSTOMER']);
    const { harness } = await openMenu();
    const logOut = Array.from(
      document.querySelectorAll<HTMLButtonElement>('.mat-mdc-menu-panel button'),
    ).find((button) => button.textContent?.includes('Log out'))!;

    logOut.click();
    logOut.click();
    TestBed.inject(HttpTestingController)
      .expectOne('/api/auth/logout')
      .flush(null, { status: 204, statusText: 'No Content' });
    await loggedOut(harness);

    expect(TestBed.inject(Router).url).toBe('/login');
  });

  it('logs out and goes to the login page even when the API cannot be reached', async () => {
    await logInAs(['CUSTOMER']);
    const { menu, harness } = await openMenu();

    await menu.clickItem({ text: /Log out$/ });
    TestBed.inject(HttpTestingController)
      .expectOne('/api/auth/logout')
      .error(new ProgressEvent('error'));
    await loggedOut(harness);

    expect(TestBed.inject(Session).loggedIn()).toBe(false);
    expect(TestBed.inject(Router).url).toBe('/login');
    expect(TestBed.inject(Session).notice()).toContain('the server could not be reached');
  });
});
