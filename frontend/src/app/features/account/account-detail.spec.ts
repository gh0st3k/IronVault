import { HarnessLoader } from '@angular/cdk/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  provideHttpClientTesting,
  TestRequest,
} from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatButtonHarness } from '@angular/material/button/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatDialogHarness } from '@angular/material/dialog/testing';
import { MatSnackBarHarness } from '@angular/material/snack-bar/testing';
import { By } from '@angular/platform-browser';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { NOTIFICATION_FETCH, NOTIFICATION_WAIT } from '../../core/notifications/notifications';
import { eventually, FakeStreams, transferEvent } from '../../../testing/fake-stream';
import { logInAs } from '../../../testing/log-in';
import { AccountStandingOrders } from '../standing-order/account-standing-orders';
import { AccountDetail } from './account-detail';
import { AccountResponse } from './models';

@Component({ template: '<h1>List</h1>' })
class List {}

const IBAN = 'ES8099990001450000000001';

function account(overrides: Partial<AccountResponse> = {}): AccountResponse {
  return {
    iban: IBAN,
    type: 'SAVINGS',
    currency: 'USD',
    balance: 2500,
    status: 'ACTIVE',
    createdAt: '2026-12-01T10:00:00Z',
    ...overrides,
  };
}

describe('AccountDetail', () => {
  let harness: RouterTestingHarness;
  let backend: HttpTestingController;
  let streams: FakeStreams;

  beforeEach(async () => {
    streams = new FakeStreams();
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'accounts', component: List },
          { path: 'accounts/:iban', component: AccountDetail },
          { path: 'transactions', component: List },
        ]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        { provide: NOTIFICATION_FETCH, useValue: streams.fetch },
        { provide: NOTIFICATION_WAIT, useValue: () => new Promise<void>(() => undefined) },
      ],
    });
    backend = TestBed.inject(HttpTestingController);
    await logInAs(['CUSTOMER']);
    harness = await RouterTestingHarness.create(`/accounts/${IBAN}`);
  });

  afterEach(() => backend.verify());

  function page(): HTMLElement {
    return harness.fixture.nativeElement;
  }

  // Lets promise chains and the resources run, then answers the request for the account
  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    TestBed.tick();
  }

  // The recent activity, the cards and the standing orders have their own specs: here the feed is
  // answered with no movements, the cards with the given ones and the orders with none, and the feed
  // requests are returned for the tests that check when the page reads it
  async function answer(
    body: object,
    init?: { status: number; statusText: string },
    cards: object[] = [],
  ): Promise<TestRequest[]> {
    await settle();
    backend.expectOne(`/api/accounts/${IBAN}`).flush(body, init);
    await settle();
    const feeds = backend.match((r) => r.url === `/api/accounts/${IBAN}/transactions/feed`);
    feeds.forEach((feed) => feed.flush({ data: [], nextCursor: null }));
    await settle();
    answerSections(cards);
    await harness.fixture.whenStable();
    return feeds;
  }

  // The sections of the cards and of the standing orders are made again whenever the account is
  // read again, so they ask again. The standing orders have their own spec: here there are none
  function answerSections(cards: object[] = [], iban = IBAN): void {
    backend.match(`/api/accounts/${iban}/cards`).forEach((request) => request.flush(cards));
    backend
      .match(`/api/accounts/${iban}/standing-orders`)
      .forEach((request) => request.flush([]));
  }

  it('shows the account in the address with its IBAN, balance and status', async () => {
    await answer(account());

    expect(page().querySelector('h1')?.textContent?.trim()).toBe('ES80 9999 0001 4500 0000 0001');
    expect(page().querySelector('.summary .iv-amount')?.textContent?.trim()).toBe('$2,500.00');
    expect(page().querySelector('.summary .iv-status')?.textContent?.trim()).toBe('Active');
    expect(page().querySelector('.summary')?.textContent).toContain('Savings account');
  });

  it('shows the problem the API answers when the account cannot be read', async () => {
    await answer(
      { title: 'Forbidden', status: 403, detail: 'You may not access this resource' },
      { status: 403, statusText: 'Forbidden' },
    );

    expect(page().querySelector('[role="alert"]')?.textContent).toContain(
      'You may not access this resource',
    );
  });

  describe('cards', () => {
    it('shows the cards of the account under its summary', async () => {
      await answer(account(), undefined, [
        {
          id: 5,
          maskedNumber: '**** **** **** 5678',
          expiry: '12/30',
          type: 'DEBIT',
          status: 'ACTIVE',
          dailyLimit: 600,
          accountIban: IBAN,
        },
      ]);

      expect(page().querySelector('iv-account-cards h2')?.textContent).toContain('Cards');
      expect(page().querySelector('iv-account-cards iv-card-tile')?.textContent).toContain('5678');
      // The daily limit is in the currency of the account
      expect(page().querySelector('iv-card-tile .limit')?.textContent).toContain('$600.00');
    });

    it('shows the standing orders of the account after its cards', async () => {
      await answer(account());

      const orders = page().querySelector('iv-account-standing-orders');
      expect(orders?.querySelector('h2')?.textContent).toContain('Standing orders');
      expect(page().querySelector('iv-account-cards ~ iv-account-standing-orders')).toBe(orders);
    });

    it('reads the account again once the bank has dealt with a standing order', async () => {
      await answer(account());
      const orders = harness.fixture.debugElement.query(By.directive(AccountStandingOrders));

      orders.componentInstance.settled.emit();
      await answer(account({ balance: 105.5 }));

      expect(page().querySelector('.summary .balance')?.textContent).toContain('105.50');
    });

    it('reads the account once more when a change comes while a read is on its way', async () => {
      await answer(account());
      const orders = harness.fixture.debugElement.query(By.directive(AccountStandingOrders));

      orders.componentInstance.settled.emit();
      await settle();
      const onItsWay = backend.expectOne(`/api/accounts/${IBAN}`);
      orders.componentInstance.settled.emit();
      await settle();
      onItsWay.flush(account({ balance: 105.5 }));
      await settle();
      answerSections();
      await answer(account({ balance: 120.5 }));

      expect(page().querySelector('.summary .balance')?.textContent).toContain('120.50');
    });

    it('does not make on the next account a read that was owed to the one before', async () => {
      const other = 'ES5399990001450000000002';
      await answer(account());
      const orders = harness.fixture.debugElement.query(By.directive(AccountStandingOrders));
      orders.componentInstance.settled.emit();
      await settle();
      // On its way and never answered: the page moves on first
      backend.expectOne(`/api/accounts/${IBAN}`);
      orders.componentInstance.settled.emit();
      await settle();

      void TestBed.inject(Router).navigateByUrl(`/accounts/${other}`);
      await settle();
      backend.expectOne(`/api/accounts/${other}`).flush(account({ iban: other }));
      await settle();
      await settle();

      backend.expectNone(`/api/accounts/${other}`);
      backend
        .expectOne((r) => r.url === `/api/accounts/${other}/transactions/feed`)
        .flush({ data: [], nextCursor: null });
      await settle();
      answerSections([], other);
      await harness.fixture.whenStable();
      expect(page().querySelector('h1')?.textContent?.trim()).toBe('ES53 9999 0001 4500 0000 0002');
    });
  });

  describe('statement', () => {
    it('offers a monthly statement of the account below its activity', async () => {
      await answer(account());

      const statement = page().querySelector('iv-account-statement');
      expect(statement?.querySelector('h2')?.textContent).toContain('Monthly statement');
      expect(page().querySelector('iv-recent-activity ~ iv-account-statement')).toBe(statement);
    });
  });

  describe('when a transfer is announced', () => {
    const FRIEND = 'ES5399990001450000000002';

    it('reads the account and its activity again if it names this account', async () => {
      await answer(account());
      await eventually(() => expect(streams.connections.length).toBe(1));

      streams.last.push(transferEvent('received', FRIEND, IBAN));

      await eventually(() => backend.expectOne(`/api/accounts/${IBAN}`).flush(account({ balance: 2525 })));
      await settle();
      const feeds = backend.match((r) => r.url === `/api/accounts/${IBAN}/transactions/feed`);
      expect(feeds.length).toBe(1);
      feeds[0].flush({ data: [], nextCursor: null });
      await settle();
      answerSections();
      await harness.fixture.whenStable();
      expect(page().querySelector('.summary .iv-amount')?.textContent?.trim()).toBe('$2,525.00');
    });

    it('reads the account once more if it is announced while a read is on its way', async () => {
      await answer(account());
      await eventually(() => expect(streams.connections.length).toBe(1));
      const orders = harness.fixture.debugElement.query(By.directive(AccountStandingOrders));
      orders.componentInstance.settled.emit();
      await settle();
      const onItsWay = backend.expectOne(`/api/accounts/${IBAN}`);

      streams.last.push(transferEvent('received', FRIEND, IBAN));
      // The page has dealt with the notice once it asks for the activity again
      await eventually(() =>
        backend
          .expectOne((r) => r.url === `/api/accounts/${IBAN}/transactions/feed`)
          .flush({ data: [], nextCursor: null }),
      );
      onItsWay.flush(account());
      await settle();
      answerSections();
      await answer(account({ balance: 2525 }));

      expect(page().querySelector('.summary .iv-amount')?.textContent?.trim()).toBe('$2,525.00');
    });

    it('leaves the page alone if it names other accounts', async () => {
      await answer(account());
      await eventually(() => expect(streams.connections.length).toBe(1));

      streams.last.push(transferEvent('received', FRIEND, 'ES2799990001450000000003'));
      streams.last.push(transferEvent('received', FRIEND, IBAN));

      // Only the second one reloads: a request for the first one would make expectOne fail
      await eventually(() => backend.expectOne(`/api/accounts/${IBAN}`).flush(account()));
      await settle();
      backend
        .match((r) => r.url === `/api/accounts/${IBAN}/transactions/feed`)
        .forEach((feed) => feed.flush({ data: [], nextCursor: null }));
      await settle();
      answerSections();
    });
  });

  describe('moving money', () => {
    // The amount field of the dialog is the app's own control: typed like a browser does
    async function typeAmount(value: string): Promise<void> {
      const input = document.querySelector<HTMLInputElement>('iv-amount-field input')!;
      input.value = value;
      input.dispatchEvent(new Event('input'));
      await harness.fixture.whenStable();
    }

    it('shows the balance of the account under the amount of a withdrawal', async () => {
      await answer(account());
      const screen = TestbedHarnessEnvironment.documentRootLoader(harness.fixture);

      await (await screen.getHarness(MatButtonHarness.with({ text: /Withdraw/ }))).click();

      expect(document.querySelector('iv-amount-field .balance')?.textContent?.trim()).toBe(
        'Balance $2,500.00',
      );
    });

    it('deposits from the account page, then shows the new balance from the API', async () => {
      await answer(account());
      const screen = TestbedHarnessEnvironment.documentRootLoader(harness.fixture);

      await (await screen.getHarness(MatButtonHarness.with({ text: /Deposit/ }))).click();
      const dialog = await screen.getHarness(MatDialogHarness);
      await typeAmount('100');
      await (await dialog.getHarness(MatButtonHarness.with({ text: 'Deposit' }))).click();
      backend.expectOne(`/api/accounts/${IBAN}/deposits`).flush(
        {
          id: 7,
          type: 'DEPOSIT',
          amount: 100,
          balanceAfter: 2600,
          currency: 'USD',
          counterpartyIban: null,
          description: null,
          createdAt: '2026-12-05T10:00:00Z',
        },
        { status: 201, statusText: 'Created' },
      );
      await answer(account({ balance: 2600 }));

      expect(page().querySelector('.summary .iv-amount')?.textContent?.trim()).toBe('$2,600.00');
      const snackBar = await screen.getHarness(MatSnackBarHarness);
      expect(await snackBar.getMessage()).toBe('Deposit done. New balance: $2,600.00.');
    });

    it('reads the account once more when a deposit is done while a read is on its way', async () => {
      await answer(account());
      const screen = TestbedHarnessEnvironment.documentRootLoader(harness.fixture);
      const orders = harness.fixture.debugElement.query(By.directive(AccountStandingOrders));
      await (await screen.getHarness(MatButtonHarness.with({ text: /Deposit/ }))).click();
      const dialog = await screen.getHarness(MatDialogHarness);
      await typeAmount('100');
      await (await dialog.getHarness(MatButtonHarness.with({ text: 'Deposit' }))).click();
      const deposit = backend.expectOne(`/api/accounts/${IBAN}/deposits`);
      orders.componentInstance.settled.emit();
      await settle();
      const onItsWay = backend.expectOne(`/api/accounts/${IBAN}`);

      deposit.flush(
        {
          id: 7,
          type: 'DEPOSIT',
          amount: 100,
          balanceAfter: 2600,
          currency: 'USD',
          counterpartyIban: null,
          description: null,
          createdAt: '2026-12-05T10:00:00Z',
        },
        { status: 201, statusText: 'Created' },
      );
      // The page has dealt with the deposit once it says so
      await eventually(() => expect(document.body.textContent).toContain('Deposit done'));
      onItsWay.flush(account());
      await settle();
      answerSections();
      await answer(account({ balance: 2600 }));

      expect(page().querySelector('.summary .iv-amount')?.textContent?.trim()).toBe('$2,600.00');
    });

    it('lists the recent activity, and reads it again after a movement', async () => {
      expect((await answer(account())).length).toBe(1);
      expect(page().querySelector('iv-recent-activity h2')?.textContent).toContain(
        'Recent activity',
      );
      const screen = TestbedHarnessEnvironment.documentRootLoader(harness.fixture);

      await (await screen.getHarness(MatButtonHarness.with({ text: /Withdraw/ }))).click();
      const dialog = await screen.getHarness(MatDialogHarness);
      await typeAmount('40');
      await (await dialog.getHarness(MatButtonHarness.with({ text: 'Withdraw' }))).click();
      backend.expectOne(`/api/accounts/${IBAN}/withdrawals`).flush(
        {
          id: 8,
          type: 'WITHDRAWAL',
          amount: 40,
          balanceAfter: 2460,
          currency: 'USD',
          counterpartyIban: null,
          description: null,
          createdAt: '2026-12-05T11:00:00Z',
        },
        { status: 201, statusText: 'Created' },
      );
      const again = await answer(account({ balance: 2460 }));

      expect(again.length).toBe(1);
      expect(again[0].request.params.has('cursor')).toBe(false);
    });

    it('leads to a transfer from this account', async () => {
      await answer(account());

      const transfer = page().querySelector<HTMLAnchorElement>('a.transfer');
      expect(transfer?.getAttribute('href')).toBe(`/transfers/new?from=${IBAN}`);
    });

    it('offers the administrator no money movements, which only the owner may make', async () => {
      await logInAs(['ADMIN']);
      await answer(account());

      const buttons = Array.from(page().querySelectorAll('.actions button, .actions a')).map(
        (action) => action.textContent?.trim(),
      );
      expect(buttons).toEqual(['Freeze account', 'Close account']);
    });

    it('offers no money movements on an account that is not active', async () => {
      await answer(account({ status: 'FROZEN' }));
      const loader = TestbedHarnessEnvironment.loader(harness.fixture);

      expect(page().querySelector('a.transfer')).toBeNull();
      for (const text of [/Deposit/, /Withdraw/]) {
        expect(await (await loader.getHarness(MatButtonHarness.with({ text }))).isDisabled()).toBe(
          true,
        );
      }
    });
  });

  describe('closing the account', () => {
    let screen: HarnessLoader;

    async function pressClose(): Promise<MatDialogHarness> {
      screen = TestbedHarnessEnvironment.documentRootLoader(harness.fixture);
      await (await screen.getHarness(MatButtonHarness.with({ text: 'Close account' }))).click();
      return screen.getHarness(MatDialogHarness);
    }

    async function choose(dialog: MatDialogHarness, button: string): Promise<void> {
      await (await dialog.getHarness(MatButtonHarness.with({ text: button }))).click();
      await settle();
    }

    it('asks first, then closes it and goes back to the list', async () => {
      await answer(account({ balance: 0 }));

      const dialog = await pressClose();
      expect(await dialog.getTitleText()).toBe('Close this account?');
      await choose(dialog, 'Close account');
      const request = backend.expectOne(`/api/accounts/${IBAN}`);
      expect(request.request.method).toBe('DELETE');
      request.flush(null, { status: 204, statusText: 'No Content' });
      await settle();
      await harness.fixture.whenStable();

      expect(TestBed.inject(Router).url).toBe('/accounts');
      const snackBar = await screen.getHarness(MatSnackBarHarness);
      expect(await snackBar.getMessage()).toContain('ES80 9999 0001 4500 0000 0001');
    });

    it('goes back to the list too when the address has the IBAN in lowercase and with spaces', async () => {
      void TestBed.inject(Router).navigateByUrl(
        '/accounts/es80%209999%200001%204500%200000%200001',
      );
      await answer(account({ balance: 0 }));

      await choose(await pressClose(), 'Close account');
      backend
        .expectOne({ method: 'DELETE', url: `/api/accounts/${IBAN}` })
        .flush(null, { status: 204, statusText: 'No Content' });
      await settle();
      await harness.fixture.whenStable();

      expect(TestBed.inject(Router).url).toBe('/accounts');
    });

    it('keeps the account when the user cancels', async () => {
      await answer(account({ balance: 0 }));

      await choose(await pressClose(), 'Cancel');

      backend.expectNone(`/api/accounts/${IBAN}`);
      expect(TestBed.inject(Router).url).toBe(`/accounts/${IBAN}`);
    });

    it('shows why the API refuses to close it', async () => {
      await answer(account());

      await choose(await pressClose(), 'Close account');
      backend
        .expectOne(`/api/accounts/${IBAN}`)
        .flush(
          { title: 'Account not empty', status: 409, detail: 'The balance must be zero to close' },
          { status: 409, statusText: 'Conflict' },
        );
      await settle();
      await harness.fixture.whenStable();

      expect(page().querySelector('[role="alert"]')?.textContent).toContain(
        'The balance must be zero to close',
      );
      expect(TestBed.inject(Router).url).toBe(`/accounts/${IBAN}`);
    });

    it('forgets that refusal when the page moves on to another account', async () => {
      const other = 'ES5399990001450000000002';
      await answer(account());
      await choose(await pressClose(), 'Close account');
      backend
        .expectOne(`/api/accounts/${IBAN}`)
        .flush(
          { title: 'Account not empty', status: 409, detail: 'The balance must be zero to close' },
          { status: 409, statusText: 'Conflict' },
        );
      await settle();
      await harness.fixture.whenStable();
      expect(page().querySelector('[role="alert"]')).not.toBeNull();

      void TestBed.inject(Router).navigateByUrl(`/accounts/${other}`);
      await settle();
      backend.expectOne(`/api/accounts/${other}`).flush(account({ iban: other }));
      await settle();
      backend
        .expectOne((r) => r.url === `/api/accounts/${other}/transactions/feed`)
        .flush({ data: [], nextCursor: null });
      await settle();
      answerSections([], other);
      await harness.fixture.whenStable();

      expect(page().querySelector('h1')?.textContent?.trim()).toBe('ES53 9999 0001 4500 0000 0002');
      expect(page().querySelector('[role="alert"]')).toBeNull();
    });

    describe('when the page moves on to another account while the first one is closing', () => {
      const other = 'ES5399990001450000000002';

      async function closeFirstThenOpenOther(): Promise<void> {
        await answer(account({ balance: 0 }));
        await choose(await pressClose(), 'Close account');
        void TestBed.inject(Router).navigateByUrl(`/accounts/${other}`);
        await settle();
        backend.expectOne(`/api/accounts/${other}`).flush(account({ iban: other, balance: 0 }));
        await settle();
        backend
          .expectOne((r) => r.url === `/api/accounts/${other}/transactions/feed`)
          .flush({ data: [], nextCursor: null });
        await settle();
        answerSections([], other);
        await harness.fixture.whenStable();
      }

      function firstClosing() {
        return backend.expectOne({ method: 'DELETE', url: `/api/accounts/${IBAN}` });
      }

      it('keeps the close of the other account going when the first one is refused', async () => {
        await closeFirstThenOpenOther();
        const first = firstClosing();
        await choose(await pressClose(), 'Close account');
        const second = backend.expectOne({ method: 'DELETE', url: `/api/accounts/${other}` });

        first.flush(
          { title: 'Account not empty', status: 409, detail: 'The balance must be zero to close' },
          { status: 409, statusText: 'Conflict' },
        );
        await settle();

        expect(page().querySelector<HTMLButtonElement>('button.close')?.disabled).toBe(true);
        second.flush(null, { status: 204, statusText: 'No Content' });
        await settle();
      });

      it('says in the snack bar that the first one was not closed when it is refused', async () => {
        await closeFirstThenOpenOther();

        firstClosing().flush(
          { title: 'Conflict', status: 409, detail: 'The balance must be zero to close' },
          { status: 409, statusText: 'Conflict' },
        );
        await settle();

        const snackBar = await screen.getHarness(MatSnackBarHarness);
        expect(await snackBar.getMessage()).toBe(
          'Account ES80 9999 0001 4500 0000 0001 was not closed. The balance must be zero to close',
        );
        expect(page().querySelector('[role="alert"]')).toBeNull();
        expect(page().querySelector('h1')?.textContent?.trim()).toBe(
          'ES53 9999 0001 4500 0000 0002',
        );
      });

      it('stays on the other account when the first one is closed', async () => {
        await closeFirstThenOpenOther();

        firstClosing().flush(null, { status: 204, statusText: 'No Content' });
        await settle();

        expect(TestBed.inject(Router).url).toBe(`/accounts/${other}`);
      });
    });

    // Leaving for the list or any other page takes the account page away; the request goes on
    describe('when the user leaves the page while the account is closing', () => {
      async function closeThenLeaveFor(url: string): Promise<TestRequest> {
        await answer(account({ balance: 0 }));
        await choose(await pressClose(), 'Close account');
        void TestBed.inject(Router).navigateByUrl(url);
        await settle();
        return backend.expectOne({ method: 'DELETE', url: `/api/accounts/${IBAN}` });
      }

      it('says in the snack bar that it was not closed when it is refused', async () => {
        const closing = await closeThenLeaveFor('/accounts');

        closing.flush(
          { title: 'Conflict', status: 409, detail: 'The balance must be zero to close' },
          { status: 409, statusText: 'Conflict' },
        );
        await settle();

        expect(TestBed.inject(Router).url).toBe('/accounts');
        const snackBar = await screen.getHarness(MatSnackBarHarness);
        expect(await snackBar.getMessage()).toBe(
          'Account ES80 9999 0001 4500 0000 0001 was not closed. The balance must be zero to close',
        );
      });

      it('leaves the user where they went when it is closed', async () => {
        const closing = await closeThenLeaveFor('/transactions');

        closing.flush(null, { status: 204, statusText: 'No Content' });
        await settle();
        await harness.fixture.whenStable();

        expect(TestBed.inject(Router).url).toBe('/transactions');
        const snackBar = await screen.getHarness(MatSnackBarHarness);
        expect(await snackBar.getMessage()).toBe(
          'Account ES80 9999 0001 4500 0000 0001 is closed.',
        );
      });
    });

    it('cannot close an account that is already closed', async () => {
      await answer(account({ status: 'CLOSED', balance: 0 }));

      const button = await TestbedHarnessEnvironment.loader(harness.fixture).getHarness(
        MatButtonHarness.with({ text: 'Close account' }),
      );
      expect(await button.isDisabled()).toBe(true);
    });
  });

  describe('freezing the account', () => {
    const STATUS_URL = `/api/accounts/${IBAN}/status`;
    const CONFLICT = { status: 409, statusText: 'Conflict' };
    const REFUSAL = {
      title: 'Conflict',
      status: 409,
      detail: `Account ${IBAN} is closed and cannot change its status`,
    };
    let screen: HarnessLoader;

    beforeEach(() => {
      screen = TestbedHarnessEnvironment.documentRootLoader(harness.fixture);
    });

    // What the page offers to do with the account, by the words of each button
    function actions(): (string | undefined)[] {
      return Array.from(page().querySelectorAll('.actions button, .actions a')).map((action) =>
        action.textContent?.replace(/\s+/g, ' ').trim(),
      );
    }

    function buttonSaying(words: RegExp): HTMLButtonElement {
      const found = Array.from(page().querySelectorAll<HTMLButtonElement>('.actions button')).find(
        (candidate) => words.test(candidate.textContent ?? ''),
      );
      if (!found) {
        throw new Error(`No button saying ${words}`);
      }
      return found;
    }

    // The one button that freezes or unfreezes, whatever it says now
    function statusButton(): HTMLButtonElement {
      return buttonSaying(/Freeze account|Unfreeze account/);
    }

    // It keeps the keyboard focus while it waits, so it says so with aria-disabled, not with disabled
    function waits(): boolean {
      return statusButton().getAttribute('aria-disabled') === 'true';
    }

    async function press(): Promise<void> {
      statusButton().click();
      await settle();
    }

    async function pressFreeze(): Promise<MatDialogHarness> {
      await press();
      return screen.getHarness(MatDialogHarness);
    }

    async function choose(dialog: MatDialogHarness, text: string): Promise<void> {
      await (await dialog.getHarness(MatButtonHarness.with({ text }))).click();
      await settle();
    }

    async function dialogs(): Promise<number> {
      return (await screen.getAllHarnesses(MatDialogHarness)).length;
    }

    function shownStatus(): string | undefined {
      return page().querySelector('.summary .iv-status')?.textContent?.trim();
    }

    describe('for the administrator', () => {
      beforeEach(() => logInAs(['ADMIN']));

      it.each([
        ['ACTIVE', ['Freeze account', 'Close account']],
        ['FROZEN', ['Unfreeze account', 'Close account']],
        ['CLOSED', ['Close account']],
      ] as const)('offers on a %s account: %j', async (status, expected) => {
        await answer(account({ status }));

        expect(actions()).toEqual(expected);
      });

      it('asks first, saying what a frozen account refuses, and sends nothing when backed out of', async () => {
        await answer(account());

        const dialog = await pressFreeze();
        expect(await dialog.getTitleText()).toBe('Freeze this account?');
        const text = await (await dialog.host()).text();
        expect(text).toContain('ES80 9999 0001 4500 0000 0001');
        expect(text).toContain('deposits, withdrawals');
        expect(text).toContain('transfers');
        await choose(dialog, 'Cancel');

        backend.expectNone(STATUS_URL);
        expect(actions()).toEqual(['Freeze account', 'Close account']);
      });

      it('opens one question however many times Freeze is pressed', async () => {
        await answer(account());

        statusButton().click();
        statusButton().click();
        await settle();

        expect(await dialogs()).toBe(1);
      });

      it('asks again once the question is closed', async () => {
        await answer(account());
        await choose(await pressFreeze(), 'Cancel');

        const again = await pressFreeze();

        expect(await again.getTitleText()).toBe('Freeze this account?');
      });

      it('freezes once confirmed, reads the account again and says so', async () => {
        await answer(account());

        await choose(await pressFreeze(), 'Freeze account');
        const request = backend.expectOne(STATUS_URL);
        expect(request.request.method).toBe('PUT');
        expect(request.request.body).toEqual({ status: 'FROZEN' });
        request.flush(account({ status: 'FROZEN' }));
        await answer(account({ status: 'FROZEN' }));

        expect(shownStatus()).toBe('Frozen');
        expect(actions()).toEqual(['Unfreeze account', 'Close account']);
        const snackBar = await screen.getHarness(MatSnackBarHarness);
        expect(await snackBar.getMessage()).toBe(
          'Account ES80 9999 0001 4500 0000 0001 is frozen.',
        );
      });

      it('unfreezes at once, without asking', async () => {
        await answer(account({ status: 'FROZEN' }));

        await press();

        expect(await dialogs()).toBe(0);
        const request = backend.expectOne(STATUS_URL);
        expect(request.request.method).toBe('PUT');
        expect(request.request.body).toEqual({ status: 'ACTIVE' });
        request.flush(account());
        await answer(account());

        expect(shownStatus()).toBe('Active');
        expect(actions()).toEqual(['Freeze account', 'Close account']);
        const snackBar = await screen.getHarness(MatSnackBarHarness);
        expect(await snackBar.getMessage()).toBe(
          'Account ES80 9999 0001 4500 0000 0001 is active again.',
        );
      });

      it('shows why the API refuses to freeze, and reads the account again', async () => {
        await answer(account());

        await choose(await pressFreeze(), 'Freeze account');
        backend.expectOne(STATUS_URL).flush(REFUSAL, CONFLICT);
        await answer(account({ status: 'CLOSED' }));

        expect(page().querySelector('[role="alert"]')?.textContent).toContain(
          'is closed and cannot change its status',
        );
        expect(actions()).toEqual(['Close account']);
      });

      it('shows why the API refuses to unfreeze, and forgets it on the next try', async () => {
        await answer(account({ status: 'FROZEN' }));

        await press();
        backend.expectOne(STATUS_URL).flush(
          { title: 'Service Unavailable', status: 503, detail: 'Try again in a moment' },
          {
            status: 503,
            statusText: 'Service Unavailable',
          },
        );
        await answer(account({ status: 'FROZEN' }));

        expect(page().querySelector('[role="alert"]')?.textContent).toContain(
          'Try again in a moment',
        );
        expect(actions()).toEqual(['Unfreeze account', 'Close account']);
        expect(waits()).toBe(false);

        await press();

        expect(page().querySelector('[role="alert"]')).toBeNull();
        backend.expectOne(STATUS_URL).flush(account());
        await answer(account());
        expect(shownStatus()).toBe('Active');
      });

      it.each([
        ['ACTIVE', 'FROZEN'],
        ['FROZEN', 'ACTIVE'],
      ] as const)(
        'waits while the request runs on a %s account, and so does Close: a second press sends nothing',
        async (from, to) => {
          await answer(account({ status: from }));

          if (from === 'ACTIVE') {
            await choose(await pressFreeze(), 'Freeze account');
          } else {
            await press();
          }

          expect(waits()).toBe(true);
          expect(buttonSaying(/Close account/).disabled).toBe(true);
          await press();
          expect(await dialogs()).toBe(0);
          backend.expectOne(STATUS_URL).flush(account({ status: to }));
          await answer(account({ status: to }));
          expect(waits()).toBe(false);
          expect(buttonSaying(/Close account/).disabled).toBe(false);
        },
      );

      it('waits until the page shows the new status', async () => {
        await answer(account({ status: 'FROZEN' }));
        await press();

        backend.expectOne(STATUS_URL).flush(account());
        await settle();

        expect(shownStatus()).toBe('Frozen');
        expect(waits()).toBe(true);
        await press();
        backend.expectNone(STATUS_URL);
        await answer(account());
        expect(waits()).toBe(false);
      });

      it('does not ask to freeze while the account is being closed', async () => {
        await answer(account({ balance: 0 }));
        buttonSaying(/Close account/).click();
        await settle();
        await choose(await screen.getHarness(MatDialogHarness), 'Close account');

        expect(waits()).toBe(true);
        await press();

        expect(await dialogs()).toBe(0);
        backend
          .expectOne({ method: 'DELETE', url: `/api/accounts/${IBAN}` })
          .flush(null, { status: 204, statusText: 'No Content' });
        await settle();
        await harness.fixture.whenStable();
      });

      it('keeps the keyboard focus on the button when the status changes', async () => {
        await answer(account({ status: 'FROZEN' }));
        const button = statusButton();
        button.focus();

        await press();
        backend.expectOne(STATUS_URL).flush(account());
        await answer(account());

        expect(statusButton()).toBe(button);
        expect(button.textContent?.trim()).toBe('Freeze account');
        expect(document.activeElement).toBe(button);
      });

      // The browser presses a focused button on Enter, again and again while the key is held, unless
      // the key event was prevented. The Enter that confirmed a freeze must not go on to undo it
      it('takes a new press of Enter and ignores one held down', async () => {
        await answer(account({ status: 'FROZEN' }));
        const enter = (repeat: boolean) =>
          new KeyboardEvent('keydown', { key: 'Enter', repeat, bubbles: true, cancelable: true });
        const held = enter(true);
        const pressed = enter(false);

        statusButton().dispatchEvent(held);
        statusButton().dispatchEvent(pressed);

        expect(held.defaultPrevented).toBe(true);
        expect(pressed.defaultPrevented).toBe(false);
      });

      it('reads the account once more when a read was on its way as the answer came', async () => {
        await answer(account({ status: 'FROZEN' }));
        await press();
        const orders = harness.fixture.debugElement.query(By.directive(AccountStandingOrders));
        orders.componentInstance.settled.emit();
        await settle();
        const onItsWay = backend.expectOne(`/api/accounts/${IBAN}`);

        backend.expectOne(STATUS_URL).flush(account());
        await settle();
        onItsWay.flush(account({ status: 'FROZEN' }));
        await settle();
        answerSections();
        await answer(account());

        expect(shownStatus()).toBe('Active');
        expect(actions()).toEqual(['Freeze account', 'Close account']);
      });

      describe('when the page moves on to another account before the answer', () => {
        const other = 'ES5399990001450000000002';

        async function unfreezeFirstThenOpenOther(): Promise<void> {
          await answer(account({ status: 'FROZEN' }));
          await press();
          void TestBed.inject(Router).navigateByUrl(`/accounts/${other}`);
          await settle();
          backend.expectOne(`/api/accounts/${other}`).flush(account({ iban: other }));
          await settle();
          backend
            .expectOne((r) => r.url === `/api/accounts/${other}/transactions/feed`)
            .flush({ data: [], nextCursor: null });
          await settle();
          answerSections([], other);
          await harness.fixture.whenStable();
        }

        it('says in the snack bar that the first one is active again, and leaves the other alone', async () => {
          await unfreezeFirstThenOpenOther();

          backend.expectOne(STATUS_URL).flush(account());
          await settle();

          backend.expectNone(`/api/accounts/${other}`);
          const snackBar = await screen.getHarness(MatSnackBarHarness);
          expect(await snackBar.getMessage()).toBe(
            'Account ES80 9999 0001 4500 0000 0001 is active again.',
          );
          expect(page().querySelector('h1')?.textContent?.trim()).toBe(
            'ES53 9999 0001 4500 0000 0002',
          );
          expect(waits()).toBe(false);
        });

        it('says in the snack bar that the first one was not unfrozen when it is refused', async () => {
          await unfreezeFirstThenOpenOther();

          backend.expectOne(STATUS_URL).flush(REFUSAL, CONFLICT);
          await settle();

          backend.expectNone(`/api/accounts/${other}`);
          const snackBar = await screen.getHarness(MatSnackBarHarness);
          expect(await snackBar.getMessage()).toBe(
            `Account ES80 9999 0001 4500 0000 0001 was not unfrozen. Account ${IBAN} is closed and cannot change its status`,
          );
          expect(page().querySelector('[role="alert"]')).toBeNull();
          expect(waits()).toBe(false);
        });

        it('keeps the button of the other account waiting for its own answer', async () => {
          await unfreezeFirstThenOpenOther();
          const first = backend.expectOne(STATUS_URL);
          await choose(await pressFreeze(), 'Freeze account');
          const second = backend.expectOne(`/api/accounts/${other}/status`);

          first.flush(account());
          await settle();

          expect(waits()).toBe(true);
          second.flush(account({ iban: other, status: 'FROZEN' }));
          await settle();
          backend
            .expectOne(`/api/accounts/${other}`)
            .flush(account({ iban: other, status: 'FROZEN' }));
          await settle();
          answerSections([], other);
          await harness.fixture.whenStable();
          expect(waits()).toBe(false);
        });
      });

      // Leaving for the list takes the account page away; the request goes on
      it('says in the snack bar that it was not frozen when the user left the page before the refusal', async () => {
        await answer(account());
        await choose(await pressFreeze(), 'Freeze account');
        void TestBed.inject(Router).navigateByUrl('/accounts');
        await settle();

        backend.expectOne(STATUS_URL).flush(REFUSAL, CONFLICT);
        await settle();

        expect(TestBed.inject(Router).url).toBe('/accounts');
        const snackBar = await screen.getHarness(MatSnackBarHarness);
        expect(await snackBar.getMessage()).toBe(
          `Account ES80 9999 0001 4500 0000 0001 was not frozen. Account ${IBAN} is closed and cannot change its status`,
        );
      });
    });

    it.each(['ACTIVE', 'FROZEN'] as const)(
      'offers a customer neither on a %s account: only an administrator freezes',
      async (status) => {
        await answer(account({ status }));

        expect(actions().join(' ')).not.toMatch(/Freeze|Unfreeze/);
      },
    );
  });
});
