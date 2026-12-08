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
import { MatFormFieldHarness } from '@angular/material/form-field/testing';
import { MatInputHarness } from '@angular/material/input/testing';
import { MatSelectHarness } from '@angular/material/select/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { NOTIFICATION_FETCH, NOTIFICATION_WAIT } from '../../core/notifications/notifications';
import { eventually, FakeStreams, transferEvent } from '../../../testing/fake-stream';
import { logInAs } from '../../../testing/log-in';
import { AccountResponse } from '../account/models';
import { TransferResponse } from './models';
import { TransferForm } from './transfer-form';

@Component({ template: '' })
class Blank {}

const MAIN = 'ES8099990001450000000001';
// Real check digits: the IBAN field checks them before the review
const SAVINGS = 'ES2699990001450000000003';
const FROZEN = 'ES9699990001450000000004';
const FRIEND = 'ES5399990001450000000002';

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

const SENT: TransferResponse = {
  id: 31,
  fromIban: SAVINGS,
  toIban: FRIEND,
  amount: 20,
  currency: 'EUR',
  description: 'Dinner',
  createdAt: '2026-12-05T10:00:00Z',
};

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;

describe('TransferForm', () => {
  let harness: RouterTestingHarness;
  let backend: HttpTestingController;
  let loader: HarnessLoader;
  let streams: FakeStreams;

  beforeEach(async () => {
    streams = new FakeStreams();
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'transfers/new', component: TransferForm },
          { path: 'accounts/:iban', component: Blank },
        ]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: NOTIFICATION_FETCH, useValue: streams.fetch },
        { provide: NOTIFICATION_WAIT, useValue: () => new Promise<void>(() => undefined) },
      ],
    });
    backend = TestBed.inject(HttpTestingController);
    await logInAs(['CUSTOMER']);
    harness = await RouterTestingHarness.create(`/transfers/new?from=${SAVINGS}`);
    loader = TestbedHarnessEnvironment.loader(harness.fixture);
    await settle();
    backend
      .expectOne('/api/customers/42/accounts')
      .flush([
        account(MAIN),
        account(SAVINGS, { type: 'SAVINGS', balance: 120.5 }),
        account(FROZEN, { status: 'FROZEN' }),
      ]);
    await harness.fixture.whenStable();
  });

  afterEach(() => backend.verify());

  function page(): HTMLElement {
    return harness.fixture.nativeElement;
  }

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    TestBed.tick();
  }

  async function type(selector: string, value: string): Promise<void> {
    await (await loader.getHarness(MatInputHarness.with({ selector }))).setValue(value);
  }

  // The amount field is the app's own control, not a Material input: typed like a browser does
  async function typeAmount(value: string): Promise<void> {
    const input = page().querySelector<HTMLInputElement>('iv-amount-field input')!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
    input.dispatchEvent(new Event('blur'));
    await harness.fixture.whenStable();
  }

  async function fillIn(to: string, amount: string, description = ''): Promise<void> {
    await typeAmount(amount);
    await type('.to-iban input', to);
    await type('.description', description);
  }

  function amountError(): string | undefined {
    return page().querySelector('iv-amount-field .error')?.textContent?.trim();
  }

  async function press(text: string | RegExp): Promise<void> {
    await (await loader.getHarness(MatButtonHarness.with({ text }))).click();
  }

  // A plain click: Material harnesses wait for a stable app, which a pending resource never is
  async function click(text: string): Promise<void> {
    Array.from(page().querySelectorAll('button'))
      .find((button) => button.textContent?.includes(text))!
      .click();
    await settle();
  }

  function myAccounts(savingsBalance = 120.5): AccountResponse[] {
    return [
      account(MAIN),
      account(SAVINGS, { type: 'SAVINGS', balance: savingsBalance }),
      account(FROZEN, { status: 'FROZEN' }),
    ];
  }

  async function sendAndCatch(): Promise<TestRequest> {
    await press(/^Send/);
    return backend.expectOne('/api/transfers');
  }

  it('reads the balances in the From list again when a transfer reaches one of the accounts', async () => {
    await eventually(() => expect(streams.connections.length).toBe(1));
    const from = await loader.getHarness(MatSelectHarness);

    streams.last.push(transferEvent('received', FRIEND, SAVINGS));

    await eventually(() =>
      backend.expectOne('/api/customers/42/accounts').flush(myAccounts(145.5)),
    );
    await settle();
    await from.open();
    const options = await from.getOptions();
    expect(await options[1].getText()).toContain('€145.50');
  });

  it('leaves the list alone for a transfer between other accounts', async () => {
    await eventually(() => expect(streams.connections.length).toBe(1));

    streams.last.push(transferEvent('received', FRIEND, 'ES0000000000000000000009'));
    await new Promise((resolve) => setTimeout(resolve, 10));
    TestBed.tick();

    backend.expectNone('/api/customers/42/accounts');
  });

  it('sends only from active accounts, starting with the one in the address', async () => {
    const from = await loader.getHarness(MatSelectHarness);
    expect(await from.getValueText()).toBe('Savings · ••0003');

    await from.open();
    const options = await from.getOptions();
    expect(options.length).toBe(2);
    expect(await options[0].getText()).toContain('ES80 9999 0001 4500 0000 0001');
  });

  it('shows a review, then sends the transfer with a UUID key and the IBAN as the API wants it', async () => {
    await fillIn('es53 9999 0001 4500 0000 0002', '20', 'Dinner');
    await press('Review transfer');

    const review = page().querySelector('.review')?.textContent ?? '';
    expect(review).toContain('ES26 9999 0001 4500 0000 0003');
    expect(review).toContain('ES53 9999 0001 4500 0000 0002');
    expect(review).toContain('€20.00');
    const request = await sendAndCatch();
    expect(request.request.body).toEqual({
      fromIban: SAVINGS,
      toIban: FRIEND,
      amount: 20,
      description: 'Dinner',
    });
    expect(request.request.headers.get('Idempotency-Key')).toMatch(UUID);
    request.flush(SENT, { status: 201, statusText: 'Created' });
    await settle();
    backend.expectOne(`/api/accounts/${SAVINGS}`).flush(account(SAVINGS, { balance: 100.5 }));
    await harness.fixture.whenStable();

    const done = page().querySelector('.done')?.textContent ?? '';
    expect(done).toContain('31');
    expect(done).toContain('€100.50');
  });

  it('sends the same key again when the first attempt got no answer', async () => {
    await fillIn(FRIEND, '20');
    await press('Review transfer');

    const first = await sendAndCatch();
    first.error(new ProgressEvent('error'));
    await settle();
    expect(page().querySelector('[role="alert"]')?.textContent).toContain('cannot be reached');
    const second = await sendAndCatch();

    expect(second.request.headers.get('Idempotency-Key')).toBe(
      first.request.headers.get('Idempotency-Key'),
    );
    second.flush(SENT, { status: 201, statusText: 'Created' });
    await settle();
    backend.expectOne(`/api/accounts/${SAVINGS}`).flush(account(SAVINGS));
  });

  it('uses a new key for a new transfer, even with the same details', async () => {
    await fillIn(FRIEND, '20');
    await press('Review transfer');
    const first = await sendAndCatch();
    first.flush(SENT, { status: 201, statusText: 'Created' });
    await settle();
    backend.expectOne(`/api/accounts/${SAVINGS}`).flush(account(SAVINGS));
    await harness.fixture.whenStable();

    await click('New transfer');
    backend.expectOne('/api/customers/42/accounts').flush(myAccounts());
    await harness.fixture.whenStable();
    await fillIn(FRIEND, '20');
    await press('Review transfer');
    const second = await sendAndCatch();

    expect(second.request.headers.get('Idempotency-Key')).not.toBe(
      first.request.headers.get('Idempotency-Key'),
    );
    second.flush(SENT, { status: 201, statusText: 'Created' });
    await settle();
    backend.expectOne(`/api/accounts/${SAVINGS}`).flush(account(SAVINGS));
  });

  it('reads the balances of the accounts again for a new transfer', async () => {
    await fillIn(FRIEND, '20');
    await press('Review transfer');
    (await sendAndCatch()).flush(SENT, { status: 201, statusText: 'Created' });
    await settle();
    backend.expectOne(`/api/accounts/${SAVINGS}`).flush(account(SAVINGS, { balance: 100.5 }));
    await harness.fixture.whenStable();

    await click('New transfer');
    backend.expectOne('/api/customers/42/accounts').flush(myAccounts(100.5));
    await harness.fixture.whenStable();

    expect(page().querySelector('iv-amount-field .balance')?.textContent?.trim()).toBe(
      'Balance €100.50',
    );
  });

  it('uses a new key once the details change', async () => {
    await fillIn(FRIEND, '20');
    await press('Review transfer');
    const first = await sendAndCatch();
    first.error(new ProgressEvent('error'));
    await settle();

    await press('Change details');
    await typeAmount('25');
    await press('Review transfer');
    const second = await sendAndCatch();

    expect(second.request.headers.get('Idempotency-Key')).not.toBe(
      first.request.headers.get('Idempotency-Key'),
    );
    second.flush(SENT, { status: 201, statusText: 'Created' });
    await settle();
    backend.expectOne(`/api/accounts/${SAVINGS}`).flush(account(SAVINGS));
  });

  it('sends one request when Send is pressed twice', async () => {
    await fillIn(FRIEND, '20');
    await press('Review transfer');

    const send = Array.from(page().querySelectorAll('button')).find((button) =>
      button.textContent?.includes('Send'),
    )!;
    send.click();
    send.click();

    backend.expectOne('/api/transfers').flush(SENT, { status: 201, statusText: 'Created' });
    await settle();
    backend.expectOne(`/api/accounts/${SAVINGS}`).flush(account(SAVINGS));
  });

  it('shows the detail and the balance when there is not enough money', async () => {
    await fillIn(FRIEND, '1000');
    await press('Review transfer');

    (await sendAndCatch()).flush(
      {
        title: 'Insufficient funds',
        status: 422,
        detail: `Account ${SAVINGS} does not have enough money for this movement`,
        balance: 120.5,
      },
      { status: 422, statusText: 'Unprocessable Content' },
    );
    await settle();

    const alert = page().querySelector('[role="alert"]')?.textContent ?? '';
    expect(alert).toContain('does not have enough money');
    expect(alert).toContain('Balance: €120.50');
    expect(page().querySelector('.to-iban')).not.toBeNull();
  });

  it('lists what is missing on top of the details and moves the focus there', async () => {
    await press('Review transfer');

    const summary = page().querySelector<HTMLElement>('iv-error-summary [role="group"]')!;
    expect(summary.textContent).toContain('Enter an amount.');
    expect(summary.textContent).toContain('Enter the IBAN of the account that receives the money.');
    expect(document.activeElement).toBe(summary);
    expect(page().querySelector('.review')).toBeNull();
  });

  it('checks the check digits of the receiving IBAN before the review', async () => {
    await fillIn('ES53 9999 0001 4500 0000 0003', '20');

    await press('Review transfer');

    const to = await loader.getHarness(MatFormFieldHarness.with({ floatingLabelText: 'To IBAN' }));
    expect(await to.getTextErrors()).toEqual(['This IBAN is not valid. Check each character.']);
    expect(page().querySelector('.review')).toBeNull();
  });

  it('refuses to send to the account the money leaves', async () => {
    await fillIn(SAVINGS, '20');

    await press('Review transfer');

    const to = await loader.getHarness(MatFormFieldHarness.with({ floatingLabelText: 'To IBAN' }));
    expect(await to.getTextErrors()).toEqual([
      'Choose an account other than the one you send from.',
    ]);
  });

  it('shows the amount large, in the currency of the account, with its balance under it', async () => {
    expect(page().querySelector('iv-amount-field .symbol')?.textContent?.trim()).toBe('€');
    expect(page().querySelector('iv-amount-field .balance')?.textContent?.trim()).toBe(
      'Balance €120.50',
    );
  });

  it('refuses an amount with three decimals before sending anything', async () => {
    await fillIn(FRIEND, '20.005');

    await press('Review transfer');

    expect(amountError()).toBe('Use at most 2 decimals.');
    expect(page().querySelector('.review')).toBeNull();
    backend.expectNone('/api/transfers');
  });

  it('says how much the Send button sends, and focuses the check and then the receipt', async () => {
    await fillIn(FRIEND, '20');
    await press('Review transfer');

    expect(document.activeElement).toBe(page().querySelector('#review-title'));
    const request = await sendAndCatch();
    request.flush(SENT, { status: 201, statusText: 'Created' });
    await settle();
    backend.expectOne(`/api/accounts/${SAVINGS}`).flush(account(SAVINGS));
    await harness.fixture.whenStable();

    expect(document.activeElement).toBe(page().querySelector('#done-title'));
    const links = [...page().querySelectorAll<HTMLAnchorElement>('.done a')];
    expect(links.map((link) => [link.textContent?.trim(), link.getAttribute('href')])).toEqual([
      ['View movement', `/transactions?iban=${SAVINGS}`],
      ['Done', `/accounts/${SAVINGS}`],
    ]);
  });
});
