import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  provideHttpClientTesting,
  TestRequest,
} from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { NOTIFICATION_FETCH, NOTIFICATION_WAIT } from '../../core/notifications/notifications';
import { eventually, FakeStreams, transferEvent } from '../../../testing/fake-stream';
import { logInAs } from '../../../testing/log-in';
import { Paged } from '../../shared/paged';
import { AccountResponse } from '../account/models';
import { TransactionResponse } from './models';
import { TransactionHistory } from './transaction-history';

const CLOSED = 'ES0499990001450000000004';
const MAIN = 'ES8099990001450000000001';
const SAVINGS = 'ES2799990001450000000003';

function account(iban: string, overrides: Partial<AccountResponse> = {}): AccountResponse {
  return {
    iban,
    type: 'CHECKING',
    currency: 'EUR',
    balance: 500,
    status: 'ACTIVE',
    createdAt: '2026-12-01T10:00:00Z',
    ...overrides,
  };
}

function movement(id: number): TransactionResponse {
  return {
    id,
    type: 'DEPOSIT',
    amount: 10,
    balanceAfter: 10 * id,
    currency: 'EUR',
    counterpartyIban: null,
    description: `Movement ${id}`,
    createdAt: '2026-12-05T10:00:00Z',
  };
}

function paged(
  content: TransactionResponse[],
  number = 0,
  totalElements = content.length,
  size = 20,
): Paged<TransactionResponse> {
  return {
    content,
    page: { size, number, totalElements, totalPages: Math.ceil(totalElements / size) },
  };
}

describe('TransactionHistory', () => {
  let harness: RouterTestingHarness;
  let backend: HttpTestingController;
  let streams: FakeStreams;

  async function open(url: string): Promise<void> {
    streams = new FakeStreams();
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: 'transactions', component: TransactionHistory }]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        { provide: NOTIFICATION_FETCH, useValue: streams.fetch },
        { provide: NOTIFICATION_WAIT, useValue: () => new Promise<void>(() => undefined) },
      ],
    });
    backend = TestBed.inject(HttpTestingController);
    await logInAs(['CUSTOMER']);
    harness = await RouterTestingHarness.create(url);
    await settle();
    backend
      .expectOne('/api/customers/42/accounts')
      .flush([account(CLOSED, { status: 'CLOSED', balance: 0 }), account(MAIN), account(SAVINGS)]);
    await settle();
  }

  afterEach(() => backend.verify());

  function page(): HTMLElement {
    return harness.fixture.nativeElement;
  }

  // Resources send their request on a tick, and answers reach the page after a macrotask
  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    TestBed.tick();
  }

  function historyOf(iban: string): TestRequest {
    return backend.expectOne((r) => r.url === `/api/accounts/${iban}/transactions`);
  }

  async function answer(request: TestRequest, body: object, init?: object): Promise<void> {
    request.flush(body, init);
    await harness.fixture.whenStable();
  }

  function rows(): string[] {
    return Array.from(page().querySelectorAll('tr.movement .text')).map(
      (cell) => cell.textContent?.trim() ?? '',
    );
  }

  // Material selects open an overlay; choosing by the DOM avoids waiting for a stable app while the
  // request the choice starts is still open
  async function choose(trigger: Element, option: string): Promise<void> {
    (trigger.querySelector('.mat-mdc-select-trigger') as HTMLElement).click();
    await settle();
    const found = Array.from(document.querySelectorAll<HTMLElement>('mat-option')).find(
      (element) => element.textContent?.includes(option),
    )!;
    found.click();
    await settle();
  }

  it('shows the first active account, twenty movements a page, newest first', async () => {
    await open('/transactions');

    const request = historyOf(MAIN);
    expect(request.request.params.get('page')).toBe('0');
    expect(request.request.params.get('size')).toBe('20');
    await answer(request, paged([movement(2), movement(1)]));
    expect(rows()).toEqual(['Movement 2', 'Movement 1']);
  });

  it('shows the account in the address when there is one', async () => {
    await open(`/transactions?iban=${SAVINGS}`);

    await answer(historyOf(SAVINGS), paged([movement(1)]));
    expect(page().querySelector('.account .mat-mdc-select-value')?.textContent).toContain(
      'ES27 9999 0001 4500 0000 0003',
    );
  });

  it('turns the page and changes the page size through the paginator', async () => {
    await open('/transactions');
    await answer(historyOf(MAIN), paged([movement(45)], 0, 45));

    page().querySelector<HTMLButtonElement>('button[aria-label="Next page"]')!.click();
    await settle();
    const next = historyOf(MAIN);
    expect(next.request.params.get('page')).toBe('1');
    await answer(next, paged([movement(25)], 1, 45));

    await choose(page().querySelector('mat-paginator mat-select')!, '50');
    const bigger = historyOf(MAIN);
    expect(bigger.request.params.get('size')).toBe('50');
    await answer(bigger, paged([movement(45)], 0, 45, 50));
  });

  it('keeps the rows and the paginator on screen while the next page loads', async () => {
    await open('/transactions');
    await answer(historyOf(MAIN), paged([movement(45)], 0, 45));

    const next = page().querySelector<HTMLButtonElement>('button[aria-label="Next page"]')!;
    next.click();
    await settle();

    expect(rows()).toEqual(['Movement 45']);
    expect(page().querySelector('button[aria-label="Next page"]')).toBe(next);
    historyOf(MAIN).flush(paged([movement(25)], 1, 45));
  });

  it('shows another account from its first page', async () => {
    await open('/transactions');
    await answer(historyOf(MAIN), paged([movement(45)], 0, 45));
    page().querySelector<HTMLButtonElement>('button[aria-label="Next page"]')!.click();
    await settle();
    await answer(historyOf(MAIN), paged([movement(25)], 1, 45));

    await choose(page().querySelector('.account mat-select')!, 'ES27 9999 0001 4500 0000 0003');

    const request = historyOf(SAVINGS);
    expect(request.request.params.get('page')).toBe('0');
    await answer(request, paged([movement(3)]));
    expect(rows()).toEqual(['Movement 3']);
  });

  describe('when a transfer is announced', () => {
    const FRIEND = 'ES5399990001450000000002';

    it('reads the movements and the accounts again if it names the account shown', async () => {
      await open('/transactions');
      await answer(historyOf(MAIN), paged([movement(1)]));
      await eventually(() => expect(streams.connections.length).toBe(1));

      streams.last.push(transferEvent('received', FRIEND, MAIN));

      await eventually(() => backend.expectOne('/api/customers/42/accounts').flush([
        account(MAIN, { balance: 525 }),
        account(SAVINGS),
      ]));
      await settle();
      await answer(historyOf(MAIN), paged([movement(2), movement(1)]));
      expect(rows()).toEqual(['Movement 2', 'Movement 1']);
    });

    it('leaves the page alone if it names another account', async () => {
      await open('/transactions');
      await answer(historyOf(MAIN), paged([movement(1)]));
      await eventually(() => expect(streams.connections.length).toBe(1));

      streams.last.push(transferEvent('received', FRIEND, SAVINGS));
      await new Promise((resolve) => setTimeout(resolve, 10));
      TestBed.tick();

      backend.expectNone('/api/customers/42/accounts');
      backend.expectNone((r) => r.url.endsWith('/transactions'));
    });

    it('keeps the account the customer chose when the accounts are read again', async () => {
      await open('/transactions');
      await answer(historyOf(MAIN), paged([movement(1)]));
      await choose(page().querySelector('.account mat-select')!, 'ES27 9999 0001 4500 0000 0003');
      await answer(historyOf(SAVINGS), paged([movement(3)]));
      await eventually(() => expect(streams.connections.length).toBe(1));

      streams.last.push(transferEvent('received', FRIEND, SAVINGS));

      await eventually(() => backend.expectOne('/api/customers/42/accounts').flush([
        account(MAIN),
        account(SAVINGS, { balance: 525 }),
      ]));
      await settle();
      await answer(historyOf(SAVINGS), paged([movement(4), movement(3)]));
      expect(rows()).toEqual(['Movement 4', 'Movement 3']);
    });
  });

  describe('filters', () => {
    async function onSecondPage(): Promise<void> {
      await open('/transactions');
      await answer(historyOf(MAIN), paged([movement(45)], 0, 45));
      page().querySelector<HTMLButtonElement>('button[aria-label="Next page"]')!.click();
      await settle();
      await answer(historyOf(MAIN), paged([movement(25)], 1, 45));
    }

    it('shows one type of movement from the first page, and all of them again', async () => {
      await onSecondPage();

      await choose(page().querySelector('.type mat-select')!, 'Transfer out');
      const filtered = historyOf(MAIN);
      expect(filtered.request.params.get('type')).toBe('TRANSFER_OUT');
      expect(filtered.request.params.get('page')).toBe('0');
      await answer(filtered, paged([movement(9)]));

      await choose(page().querySelector('.type mat-select')!, 'All types');
      const all = historyOf(MAIN);
      expect(all.request.params.has('type')).toBe(false);
      await answer(all, paged([movement(9)]));
    });

    it('offers the types a customer can filter by', async () => {
      await open('/transactions');
      await answer(historyOf(MAIN), paged([movement(1)]));

      (page().querySelector('.type .mat-mdc-select-trigger') as HTMLElement).click();
      await settle();
      const options = Array.from(document.querySelectorAll('mat-option')).map((option) =>
        option.textContent?.trim(),
      );
      expect(options).toEqual([
        'All types',
        'Deposit',
        'Withdrawal',
        'Transfer in',
        'Transfer out',
        'Card payment',
      ]);
    });

    it('searches the description once the user stops typing, from the first page', async () => {
      await onSecondPage();

      const input = page().querySelector<HTMLInputElement>('.description input')!;
      input.value = 'rent';
      input.dispatchEvent(new Event('input'));
      await settle();
      backend.expectNone((r) => r.url === `/api/accounts/${MAIN}/transactions`);

      await new Promise((resolve) => setTimeout(resolve, 350));
      await settle();
      const request = historyOf(MAIN);
      expect(request.request.params.get('description')).toBe('rent');
      expect(request.request.params.get('page')).toBe('0');
      await answer(request, paged([]));
      expect(page().querySelector('.empty')?.textContent).toContain('No movements match');
    });
  });

  it('never shows the rows of one account under another', async () => {
    await open('/transactions');
    await answer(historyOf(MAIN), paged([movement(45)], 0, 45));

    await choose(page().querySelector('.account mat-select')!, 'ES27 9999 0001 4500 0000 0003');

    expect(rows()).toEqual([]);
    expect(page().querySelector('mat-progress-bar')).not.toBeNull();
    await answer(historyOf(SAVINGS), paged([movement(3)]));
    expect(rows()).toEqual(['Movement 3']);
  });

  it('says the account has no movements yet when nothing is filtered', async () => {
    await open('/transactions');

    await answer(historyOf(MAIN), paged([]));

    const empty = page().querySelector('.empty')?.textContent ?? '';
    expect(empty).toContain('No movements yet');
    expect(empty).not.toContain('match');
    expect(page().querySelector('table')).toBeNull();
  });

  it('says no movement matches when a filter is set', async () => {
    await open('/transactions');
    await answer(historyOf(MAIN), paged([movement(1)]));

    await choose(page().querySelector('.type mat-select')!, 'Card payment');
    await answer(historyOf(MAIN), paged([]));

    expect(page().querySelector('.empty')?.textContent).toContain('No movements match');
  });

  it('shows the problem with a way to try again', async () => {
    await open('/transactions');

    await answer(
      historyOf(MAIN),
      { title: 'Forbidden', status: 403, detail: 'You may not access this resource' },
      { status: 403, statusText: 'Forbidden' },
    );

    expect(page().querySelector('[role="alert"]')?.textContent).toContain(
      'You may not access this resource',
    );
    Array.from(page().querySelectorAll('button'))
      .find((button) => button.textContent?.includes('Try again'))!
      .click();
    await settle();
    await answer(historyOf(MAIN), paged([movement(1)]));
    expect(rows()).toEqual(['Movement 1']);
  });
});
