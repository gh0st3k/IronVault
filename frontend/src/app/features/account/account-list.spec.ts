import { HarnessLoader } from '@angular/cdk/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatButtonHarness } from '@angular/material/button/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatDialogHarness } from '@angular/material/dialog/testing';
import { MatSelectHarness } from '@angular/material/select/testing';
import { MatSnackBarHarness } from '@angular/material/snack-bar/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { NOTIFICATION_FETCH, NOTIFICATION_WAIT } from '../../core/notifications/notifications';
import { eventually, FakeStreams, transferEvent } from '../../../testing/fake-stream';
import { logInAs } from '../../../testing/log-in';
import { AccountList } from './account-list';
import { AccountResponse } from './models';

@Component({ template: '' })
class Blank {}

function account(overrides: Partial<AccountResponse>): AccountResponse {
  return {
    iban: 'ES8099990001450000000001',
    type: 'CHECKING',
    currency: 'EUR',
    balance: 0,
    status: 'ACTIVE',
    createdAt: '2026-12-01T10:00:00Z',
    ...overrides,
  };
}

describe('AccountList', () => {
  let harness: RouterTestingHarness;
  let backend: HttpTestingController;
  let streams: FakeStreams;

  beforeEach(async () => {
    streams = new FakeStreams();
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'accounts', component: AccountList },
          { path: 'accounts/:iban', component: Blank },
        ]),
        provideHttpClient(),
        provideHttpClientTesting(),
        // Dialogs and snack bars close at once instead of after their animation
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        { provide: NOTIFICATION_FETCH, useValue: streams.fetch },
        { provide: NOTIFICATION_WAIT, useValue: () => new Promise<void>(() => undefined) },
      ],
    });
    backend = TestBed.inject(HttpTestingController);
    await logInAs(['CUSTOMER']);
    harness = await RouterTestingHarness.create('/accounts');
  });

  afterEach(() => backend.verify());

  function page(): HTMLElement {
    return harness.fixture.nativeElement;
  }

  function rows(): HTMLElement[] {
    return Array.from(page().querySelectorAll<HTMLElement>('.account'));
  }

  // Answers the request for the accounts, once the resource has had a tick to send it
  async function answer(body: object, init?: { status: number; statusText: string }) {
    await new Promise((resolve) => setTimeout(resolve));
    TestBed.tick();
    backend.expectOne('/api/customers/42/accounts').flush(body, init);
    await harness.fixture.whenStable();
  }

  it('shows a progress bar while the accounts load', () => {
    expect(page().querySelector('mat-progress-bar')).not.toBeNull();
    backend.expectOne('/api/customers/42/accounts');
  });

  it('lists the accounts of the customer who is logged in', async () => {
    await answer([account({ balance: 1234.5 }), account({ iban: 'ES0000000000000000000002' })]);

    expect(rows().length).toBe(2);
    expect(rows()[0].querySelector('.iv-amount')?.textContent?.trim()).toBe('€1,234.50');
    expect(page().querySelector('mat-progress-bar')).toBeNull();
  });

  it('says there are no accounts yet and offers to open one', async () => {
    await answer([]);

    expect(page().querySelector('.empty')?.textContent).toContain('No accounts yet');
    expect(page().querySelector('.empty button')?.textContent).toContain('Open an account');
    expect(rows()).toEqual([]);
  });

  it('shows the problem the API answers and loads again on Try again', async () => {
    await answer(
      { title: 'Forbidden', status: 403, detail: 'You may not access this resource' },
      { status: 403, statusText: 'Forbidden' },
    );

    expect(page().querySelector('[role="alert"]')?.textContent).toContain(
      'You may not access this resource',
    );
    page().querySelector<HTMLButtonElement>('[role="alert"] button')!.click();
    TestBed.tick();
    await answer([account({})]);
    expect(rows().length).toBe(1);
  });

  describe('when a transfer is announced', () => {
    const FRIEND = 'ES5399990001450000000002';

    it('reads the accounts again if it reaches one of them', async () => {
      await answer([account({})]);
      await eventually(() => expect(streams.connections.length).toBe(1));

      streams.last.push(transferEvent('received', FRIEND, 'ES8099990001450000000001'));

      await eventually(() =>
        backend.expectOne('/api/customers/42/accounts').flush([account({ balance: 25 })]),
      );
      await harness.fixture.whenStable();
      expect(rows()[0].querySelector('.iv-amount')?.textContent?.trim()).toBe('€25.00');
    });

    it('leaves the accounts alone if it is between other accounts', async () => {
      await answer([account({})]);
      await eventually(() => expect(streams.connections.length).toBe(1));

      streams.last.push(transferEvent('sent', FRIEND, 'ES2799990001450000000003'));
      streams.last.push(transferEvent('sent', 'ES8099990001450000000001', FRIEND));

      // Only the second one reloads: a request for the first one would make expectOne fail
      await eventually(() => backend.expectOne('/api/customers/42/accounts').flush([account({})]));
    });
  });

  describe('opening an account', () => {
    let screen: HarnessLoader;

    beforeEach(async () => {
      await answer([]);
      screen = TestbedHarnessEnvironment.documentRootLoader(harness.fixture);
      await (await screen.getHarness(MatButtonHarness.with({ text: /Open an account/ }))).click();
    });

    async function choose(label: string, option: string | RegExp): Promise<void> {
      const dialog = await screen.getHarness(MatDialogHarness);
      const select = await dialog.getHarness(MatSelectHarness.with({ selector: `[aria-label="${label}"]` }));
      await select.open();
      await select.clickOptions({ text: option });
    }

    async function pressOpen(): Promise<void> {
      const dialog = await screen.getHarness(MatDialogHarness);
      await (await dialog.getHarness(MatButtonHarness.with({ text: 'Open account' }))).click();
    }

    it('posts the type and currency, then reloads the list and names the new IBAN', async () => {
      await choose('Type', 'Savings');
      await choose('Currency', /USD/);
      await pressOpen();

      const request = backend.expectOne('/api/customers/42/accounts');
      expect(request.request.method).toBe('POST');
      expect(request.request.body).toEqual({ type: 'SAVINGS', currency: 'USD' });
      request.flush(account({ type: 'SAVINGS', currency: 'USD' }), {
        status: 201,
        statusText: 'Created',
      });
      await harness.fixture.whenStable();
      await answer([account({ type: 'SAVINGS', currency: 'USD' })]);

      expect(await screen.getAllHarnesses(MatDialogHarness)).toEqual([]);
      expect(rows().length).toBe(1);
      const snackBar = await screen.getHarness(MatSnackBarHarness);
      expect(await snackBar.getMessage()).toContain('ES80 9999 0001 4500 0000 0001');
    });

    it('opens a checking account in euros unless the customer chooses otherwise', async () => {
      await pressOpen();

      const request = backend.expectOne('/api/customers/42/accounts');
      expect(request.request.body).toEqual({ type: 'CHECKING', currency: 'EUR' });
      request.flush(account({}), { status: 201, statusText: 'Created' });
      await harness.fixture.whenStable();
      await answer([account({})]);
    });

    it('keeps the dialog open with the reason when the API refuses', async () => {
      await pressOpen();

      backend
        .expectOne('/api/customers/42/accounts')
        .flush(
          { title: 'Customer closed', status: 409, detail: 'Customer 42 is closed' },
          { status: 409, statusText: 'Conflict' },
        );
      await harness.fixture.whenStable();

      const dialog = await screen.getHarness(MatDialogHarness);
      expect(await (await dialog.host()).text()).toContain('Customer 42 is closed');
    });
  });
});
