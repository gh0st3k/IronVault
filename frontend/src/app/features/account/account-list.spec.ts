import { HarnessLoader } from '@angular/cdk/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatButtonHarness } from '@angular/material/button/testing';
import { MatButtonToggleGroupHarness } from '@angular/material/button-toggle/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatDialogHarness } from '@angular/material/dialog/testing';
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

const ACCOUNTS_URL = '/api/customers/42/accounts';
const TOTAL_URL = '/api/customers/42/total-balance?currency=EUR';
const TOTAL = { currency: 'EUR', total: 1234.5, accounts: 1, fetchedAt: null };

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

  // Lets a resource send its request; whenStable would wait for the answer, so it comes only after it
  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    TestBed.tick();
  }

  // Answers the request for the accounts alone
  async function answerAccounts(body: object, init?: { status: number; statusText: string }) {
    await settle();
    backend.expectOne(ACCOUNTS_URL).flush(body, init);
    await settle();
  }

  // Answers the request for the total balance, which the page makes once it has an open account
  async function answerTotal(body: object = TOTAL, init?: { status: number; statusText: string }) {
    await settle();
    backend.expectOne(TOTAL_URL).flush(body, init);
    await harness.fixture.whenStable();
  }

  // Answers the request for the accounts, and the one for their total when the page makes it
  async function answer(body: object, init?: { status: number; statusText: string }) {
    await answerAccounts(body, init);
    if (Array.isArray(body) && body.some((each: AccountResponse) => each.status !== 'CLOSED')) {
      await answerTotal();
    }
    await harness.fixture.whenStable();
  }

  function totalLine(): HTMLElement | null {
    return page().querySelector<HTMLElement>('iv-total-balance');
  }

  it('shows a progress bar while the accounts load', () => {
    expect(page().querySelector('mat-progress-bar')).not.toBeNull();
    backend.expectOne(ACCOUNTS_URL);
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

  describe('the total balance', () => {
    it('is the one the bank answers, above the accounts', async () => {
      await answerAccounts([account({ balance: 1000 }), account({ iban: 'ES0000000000000000000002' })]);
      await answerTotal({ ...TOTAL, total: 1234.5, accounts: 2 });

      expect(totalLine()?.querySelector('.total')?.textContent?.trim()).toBe('€1,234.50');
      expect(totalLine()?.textContent).toContain('Across 2 open accounts');
      expect(page().querySelector('iv-total-balance + iv-account-table')).not.toBeNull();
    });

    it('holds the quick actions to transfer and to open an account', async () => {
      await answerAccounts([account({ balance: 1000 })]);
      await answerTotal();

      const actions = Array.from(totalLine()!.querySelectorAll<HTMLElement>('.actions > *'));
      expect(actions.map((action) => action.textContent)).toEqual([
        expect.stringContaining('Transfer'),
        expect.stringContaining('Open an account'),
      ]);
      expect(actions[0].getAttribute('href')).toBe('/transfers/new');
    });

    it('keeps the actions on their own when every account is closed', async () => {
      await answer([account({ status: 'CLOSED' })]);

      expect(totalLine()).toBeNull();
      expect(page().querySelector('.actions')?.textContent).toContain('Open an account');
    });

    it('is not asked for a customer without accounts', async () => {
      await answer([]);

      expect(totalLine()).toBeNull();
    });

    it('is not asked when every account is closed', async () => {
      await answerAccounts([account({ status: 'CLOSED' })]);

      backend.expectNone(TOTAL_URL);
      expect(totalLine()).toBeNull();
      expect(rows().length).toBe(1);
    });

    it('is asked for a frozen account too: it still holds its money', async () => {
      await answer([account({ status: 'FROZEN' }), account({ status: 'CLOSED' })]);

      expect(totalLine()?.querySelector('.total')?.textContent?.trim()).toBe('€1,234.50');
    });

    it('leaves the accounts on screen when the bank cannot answer it', async () => {
      await answerAccounts([account({ balance: 20 })]);
      await answerTotal(
        { title: 'Service Unavailable', status: 503, detail: 'Exchange rates are not available right now' },
        { status: 503, statusText: 'Service Unavailable' },
      );

      expect(totalLine()?.querySelector('[role="alert"]')?.textContent).toContain(
        'Exchange rates are not available right now',
      );
      expect(rows()[0].querySelector('.iv-amount')?.textContent?.trim()).toBe('€20.00');
    });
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

      await eventually(() => backend.expectOne(ACCOUNTS_URL).flush([account({ balance: 25 })]));
      // The new accounts ask for their total again
      await answerTotal({ ...TOTAL, total: 25 });
      expect(rows()[0].querySelector('.iv-amount')?.textContent?.trim()).toBe('€25.00');
      expect(totalLine()?.querySelector('.total')?.textContent?.trim()).toBe('€25.00');
    });

    it('leaves the accounts alone if it is between other accounts', async () => {
      await answer([account({})]);
      await eventually(() => expect(streams.connections.length).toBe(1));

      streams.last.push(transferEvent('sent', FRIEND, 'ES2799990001450000000003'));
      streams.last.push(transferEvent('sent', 'ES8099990001450000000001', FRIEND));

      // Only the second one reloads: a request for the first one would make expectOne fail
      await eventually(() => backend.expectOne(ACCOUNTS_URL).flush([account({})]));
      await answerTotal();
    });
  });

  describe('opening an account', () => {
    let screen: HarnessLoader;

    beforeEach(async () => {
      await answer([]);
      screen = TestbedHarnessEnvironment.documentRootLoader(harness.fixture);
      await (await screen.getHarness(MatButtonHarness.with({ text: /Open an account/ }))).click();
    });

    // Type and currency are segments, each group labelled by the words above it
    async function choose(label: string, option: string): Promise<void> {
      const dialog = await screen.getHarness(MatDialogHarness);
      const labelId = label === 'Type' ? 'account-type-label' : 'account-currency-label';
      const group = await dialog.getHarness(
        MatButtonToggleGroupHarness.with({ selector: `[aria-labelledby="${labelId}"]` }),
      );
      await (await group.getToggles({ text: option }))[0].check();
    }

    async function pressOpen(): Promise<void> {
      const dialog = await screen.getHarness(MatDialogHarness);
      await (await dialog.getHarness(MatButtonHarness.with({ text: 'Open account' }))).click();
    }

    it('posts the type and currency, then reloads the list and names the new IBAN', async () => {
      await choose('Type', 'Savings');
      await choose('Currency', 'USD');
      await pressOpen();

      const request = backend.expectOne(ACCOUNTS_URL);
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

    it('names the chosen currency under its segments', async () => {
      const hint = () => document.querySelector('#account-currency-hint')?.textContent?.trim();
      expect(hint()).toBe('EUR, euro');

      await choose('Currency', 'GBP');

      expect(hint()).toContain('GBP');
    });

    it('opens a checking account in euros unless the customer chooses otherwise', async () => {
      await pressOpen();

      const request = backend.expectOne(ACCOUNTS_URL);
      expect(request.request.body).toEqual({ type: 'CHECKING', currency: 'EUR' });
      request.flush(account({}), { status: 201, statusText: 'Created' });
      await harness.fixture.whenStable();
      await answer([account({})]);
    });

    it('keeps the dialog open with the reason when the API refuses', async () => {
      await pressOpen();

      backend
        .expectOne(ACCOUNTS_URL)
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
