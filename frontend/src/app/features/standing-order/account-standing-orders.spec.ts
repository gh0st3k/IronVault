import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatButtonHarness } from '@angular/material/button/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatDialogHarness } from '@angular/material/dialog/testing';
import { MatInputHarness } from '@angular/material/input/testing';
import { MatSnackBarHarness } from '@angular/material/snack-bar/testing';
import { logInAs } from '../../../testing/log-in';
import { AccountResponse } from '../account/models';
import { AccountStandingOrders, STANDING_ORDER_POLLING } from './account-standing-orders';
import { StandingOrderResponse } from './models';
import { TODAY } from './today';

const IBAN = 'ES8099990001450000000001';
const BRUNO = 'ES8899990001440000000003';
const URL = `/api/accounts/${IBAN}/standing-orders`;
// The tests run on 7 December 2026
const NOW = '2026-12-07T10:00:00Z';
// Short, so a test that waits for the next read takes milliseconds
const DELAY_MS = 10;

function account(overrides: Partial<AccountResponse> = {}): AccountResponse {
  return {
    iban: IBAN,
    type: 'CHECKING',
    currency: 'EUR',
    balance: 100,
    status: 'ACTIVE',
    createdAt: '2026-12-01T10:00:00Z',
    ...overrides,
  };
}

// An order whose next payment is a month away, so the section has nothing to wait for
function order(overrides: Partial<StandingOrderResponse> = {}): StandingOrderResponse {
  return {
    id: 3,
    fromIban: IBAN,
    toIban: BRUNO,
    amount: 15,
    description: 'Gym',
    dayOfMonth: 7,
    nextRunOn: '2027-01-07',
    lastRunOn: null,
    lastStatus: null,
    cancelledAt: null,
    createdAt: '2026-12-01T09:00:00Z',
    ...overrides,
  };
}

const DUE = order({ nextRunOn: '2026-12-07' });
const PAID = order({ nextRunOn: '2027-01-07', lastRunOn: '2026-12-07', lastStatus: 'PAID' });

describe('AccountStandingOrders', () => {
  let fixture: ComponentFixture<AccountStandingOrders>;
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        { provide: TODAY, useValue: () => new Date(NOW) },
        { provide: STANDING_ORDER_POLLING, useValue: { delayMs: DELAY_MS, maxReads: 2 } },
      ],
    });
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    TestBed.tick();
  }

  // Long enough for the section to ask again, when it is going to
  async function waitForNextRead(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve, DELAY_MS * 4));
    TestBed.tick();
  }

  function page(): HTMLElement {
    return fixture.nativeElement;
  }

  function text(): string {
    return (page().textContent ?? '').replace(/\s+/g, ' ');
  }

  // Shows the orders of an account and answers the request that reads them
  async function show(
    orders: StandingOrderResponse[] | { body: object; status: number; statusText: string },
    current = account(),
  ): Promise<void> {
    fixture = TestBed.createComponent(AccountStandingOrders);
    fixture.componentRef.setInput('account', current);
    await settle();
    const request = backend.expectOne(URL);
    if (Array.isArray(orders)) {
      request.flush(orders);
    } else {
      request.flush(orders.body, { status: orders.status, statusText: orders.statusText });
    }
    await fixture.whenStable();
  }

  // The list is read again after a change: answers that request with the given orders
  async function answerReload(orders: StandingOrderResponse[]): Promise<void> {
    await settle();
    backend.expectOne(URL).flush(orders);
    await fixture.whenStable();
  }

  async function button(label: string | RegExp) {
    return TestbedHarnessEnvironment.loader(fixture).getHarness(
      MatButtonHarness.with({ text: label }),
    );
  }

  async function openDialog(): Promise<MatDialogHarness> {
    return TestbedHarnessEnvironment.documentRootLoader(fixture).getHarness(MatDialogHarness);
  }

  async function snackBarText(): Promise<string> {
    const snackBar = await TestbedHarnessEnvironment.documentRootLoader(fixture).getHarness(
      MatSnackBarHarness,
    );
    return snackBar.getMessage();
  }

  function items(): HTMLElement[] {
    return Array.from(page().querySelectorAll<HTMLElement>('.item'));
  }

  // The bar under an order the section is waiting for
  function waitingBar(): Element | null {
    return page().querySelector('mat-progress-bar[aria-label="Waiting for the bank to pay"]');
  }

  it('shows a progress bar while the orders load', async () => {
    fixture = TestBed.createComponent(AccountStandingOrders);
    fixture.componentRef.setInput('account', account());
    await settle();

    expect(page().querySelector('mat-progress-bar')).not.toBeNull();
    backend.expectOne(URL);
  });

  it('shows what each order pays, to whom and when', async () => {
    await show([order(), order({ id: 4, amount: 250.5, description: null, dayOfMonth: 1 })]);

    expect(items().length).toBe(2);
    const first = items()[0].textContent!.replace(/\s+/g, ' ');
    expect(first).toContain('€15.00');
    expect(first).toContain('to ES88 9999 0001 4400 0000 0003');
    expect(first).toContain('Gym');
    expect(first).toContain('Every month on day 7');
    expect(first).toContain('Next payment Jan 7, 2027');
    expect(items()[1].textContent).toContain('€250.50');
    expect(page().querySelector('mat-progress-bar')).toBeNull();
  });

  it('says how the last payment went', async () => {
    await show([PAID, order({ id: 4, lastRunOn: '2026-12-07', lastStatus: 'FAILED' })]);

    expect(items()[0].textContent!.replace(/\s+/g, ' ')).toContain('Paid on Dec 7, 2026');
    expect(items()[1].textContent!.replace(/\s+/g, ' ')).toContain('Not paid on Dec 7, 2026');
  });

  it('says there are no orders and offers to set one up', async () => {
    await show([]);

    expect(page().querySelector('.empty')?.textContent).toContain('No standing orders');
    expect(items()).toEqual([]);
    expect(await button(/New standing order/)).toBeTruthy();
  });

  it('offers a new order on an active account only', async () => {
    await show([], account({ status: 'FROZEN' }));

    expect(text()).not.toContain('New standing order');
    expect(text()).toContain('only be set up on an active account');
  });

  it('lets the administrator read and cancel orders, but not set one up', async () => {
    await logInAs(['ADMIN']);
    await show([order()]);

    expect(text()).not.toContain('New standing order');
    expect(await button('Cancel order')).toBeTruthy();
  });

  it('shows the problem the API answers when the orders cannot be read, and tries again', async () => {
    await show({
      body: { title: 'Forbidden', status: 403, detail: 'You may not access this resource' },
      status: 403,
      statusText: 'Forbidden',
    });

    expect(page().querySelector('[role="alert"]')?.textContent).toContain(
      'You may not access this resource',
    );
    page().querySelector<HTMLButtonElement>('[role="alert"] button')!.click();
    await answerReload([order()]);
    expect(items().length).toBe(1);
  });

  describe('an order whose day is today', () => {
    it('says the bank pays it within a minute', async () => {
      await show([DUE]);

      expect(text()).toContain('Due today');
      expect(text()).toContain('The bank pays it within a minute');
      expect(text()).not.toContain('Next payment');
      expect(waitingBar()).not.toBeNull();
      backend.match(URL);
    });

    it('reads the orders again by itself until the bank has paid it', async () => {
      await show([DUE]);

      await waitForNextRead();
      backend.expectOne(URL).flush([PAID]);
      await fixture.whenStable();

      expect(text()).toContain('Paid on Dec 7, 2026');
      expect(text()).toContain('Next payment Jan 7, 2027');
      expect(text()).not.toContain('Due today');

      await waitForNextRead();
      backend.expectNone(URL);
    });

    it('shows no progress bar of its own while it reads again', async () => {
      await show([DUE]);
      await waitForNextRead();
      const reading = backend.expectOne(URL);

      expect(page().querySelector('mat-progress-bar[aria-label="Loading the standing orders"]')).toBeNull();
      expect(items().length).toBe(1);
      reading.flush([PAID]);
      await fixture.whenStable();
    });

    it('stops asking after a while when the bank does not pay', async () => {
      await show([DUE]);

      await waitForNextRead();
      backend.expectOne(URL).flush([DUE]);
      await fixture.whenStable();
      await waitForNextRead();
      backend.expectOne(URL).flush([DUE]);
      await fixture.whenStable();

      await waitForNextRead();
      backend.expectNone(URL);
      expect(text()).toContain('Due today');
      expect(text()).toContain('The bank has not paid it yet');
      expect(text()).not.toContain('within a minute');
      expect(waitingBar()).toBeNull();
    });

    it('tells the page once the bank has dealt with the order', async () => {
      await show([DUE]);
      let told = 0;
      fixture.componentInstance.settled.subscribe(() => told++);

      await waitForNextRead();
      backend.expectOne(URL).flush([DUE]);
      await fixture.whenStable();
      expect(told).toBe(0);

      await waitForNextRead();
      backend.expectOne(URL).flush([PAID]);
      await fixture.whenStable();
      expect(told).toBe(1);
    });

    it('shows the problem when one of its own reads fails, and goes on once a retry works', async () => {
      await show([DUE]);
      await waitForNextRead();
      backend
        .expectOne(URL)
        .flush(
          { title: 'Service Unavailable', status: 503, detail: 'Try again in a moment' },
          { status: 503, statusText: 'Service Unavailable' },
        );
      await fixture.whenStable();

      expect(page().querySelector('[role="alert"]')?.textContent).toContain('Try again in a moment');
      await waitForNextRead();
      backend.expectNone(URL);

      page().querySelector<HTMLButtonElement>('[role="alert"] button')!.click();
      await answerReload([DUE]);
      await waitForNextRead();
      backend.expectOne(URL).flush([PAID]);
      await fixture.whenStable();
      expect(text()).toContain('Paid on Dec 7, 2026');
    });
  });

  it('does not read the orders again when the page reads the same account again', async () => {
    await show([order()]);

    fixture.componentRef.setInput('account', account({ balance: 85 }));
    await settle();

    backend.expectNone(URL);
    expect(items().length).toBe(1);
    expect(page().querySelector('mat-progress-bar')).toBeNull();
  });

  it('does not read again when no order is due', async () => {
    await show([order()]);

    await waitForNextRead();

    backend.expectNone(URL);
  });

  describe('setting up an order', () => {
    async function setUp(created: StandingOrderResponse): Promise<void> {
      await (await button(/New standing order/)).click();
      const dialog = await openDialog();
      await (await dialog.getHarness(MatInputHarness.with({ selector: '.to-iban input' }))).setValue(BRUNO);
      // The amount field is the app's own control, not a Material input: typed like a browser does
      const amount = document.querySelector<HTMLInputElement>('iv-amount-field input')!;
      amount.value = '15';
      amount.dispatchEvent(new Event('input'));
      await (await dialog.getHarness(MatButtonHarness.with({ text: 'Set up' }))).click();
      const request = backend.expectOne(URL);
      expect(request.request.method).toBe('POST');
      request.flush(created, { status: 201, statusText: 'Created' });
      await settle();
    }

    it('opens the form for this account, then reads the orders again and says so', async () => {
      await show([]);

      await setUp(order());
      await answerReload([order()]);

      expect(items().length).toBe(1);
      expect(await snackBarText()).toBe('Standing order set up. The bank pays it on its day.');
    });

    it('says the first payment comes within a minute when the day is today', async () => {
      await show([]);

      await setUp(DUE);
      await answerReload([PAID]);

      expect(await snackBarText()).toBe(
        'Standing order set up. The bank makes the first payment within a minute.',
      );
    });

    it('waits for the bank again after an order is set up, even when it had stopped', async () => {
      await show([DUE]);
      for (let read = 0; read < 2; read++) {
        await waitForNextRead();
        backend.expectOne(URL).flush([DUE]);
        await fixture.whenStable();
      }
      await waitForNextRead();
      backend.expectNone(URL);

      const second = order({ id: 4, nextRunOn: '2026-12-07' });
      await setUp(second);
      await answerReload([DUE, second]);

      expect(waitingBar()).not.toBeNull();
      await waitForNextRead();
      backend.expectOne(URL).flush([PAID, { ...PAID, id: 4 }]);
      await fixture.whenStable();
      expect(text()).not.toContain('Due today');
    });

    it('reads again when a read was on its way while the order was set up', async () => {
      await show([DUE]);
      await waitForNextRead();
      const onItsWay = backend.expectOne(URL);

      // By hand in the DOM: the harnesses would wait for the read that is on its way
      page().querySelector<HTMLButtonElement>('.heading button')!.click();
      await settle();
      const form = document.querySelector<HTMLElement>('mat-dialog-container')!;
      for (const [field, value] of [
        ['.to-iban input', BRUNO],
        ['iv-amount-field input', '15'],
      ]) {
        const input = form.querySelector<HTMLInputElement>(field)!;
        input.value = value;
        input.dispatchEvent(new Event('input', { bubbles: true }));
      }
      form.querySelector<HTMLButtonElement>('button[type="submit"]')!.click();
      await settle();
      backend
        .expectOne((request) => request.method === 'POST' && request.url === URL)
        .flush(order({ id: 4 }), { status: 201, statusText: 'Created' });
      await settle();
      await settle();

      // The read that left before the new order existed comes back without it, and with nothing due
      onItsWay.flush([PAID]);
      await settle();

      backend.expectOne(URL).flush([PAID, order({ id: 4 })]);
      await fixture.whenStable();
      expect(items().length).toBe(2);
    });

    it('reads nothing again when the form is closed without an order', async () => {
      await show([]);
      await (await button(/New standing order/)).click();

      await (await (await openDialog()).getHarness(MatButtonHarness.with({ text: 'Cancel' }))).click();
      await settle();

      backend.expectNone(URL);
    });

    it('opens one form however many times the button is pressed', async () => {
      await show([]);
      const open = page().querySelector<HTMLButtonElement>('.heading button')!;

      open.click();
      open.click();
      await settle();

      const dialogs = await TestbedHarnessEnvironment.documentRootLoader(fixture).getAllHarnesses(
        MatDialogHarness,
      );
      expect(dialogs.length).toBe(1);
    });
  });

  describe('cancelling an order', () => {
    async function pressCancel(): Promise<MatDialogHarness> {
      await (await button('Cancel order')).click();
      return openDialog();
    }

    it('names the button after the order, for a screen reader', async () => {
      await show([order()]);

      const cancel = await (await button('Cancel order')).host();

      expect(await cancel.getAttribute('aria-label')).toBe(
        'Cancel order of €15.00 to ES88 9999 0001 4400 0000 0003',
      );
    });

    it('asks first, saying what stops and what stays', async () => {
      await show([order()]);

      const dialog = await pressCancel();

      const words = await (await dialog.host()).text();
      expect(words).toContain('€15.00');
      expect(words).toContain('ES88 9999 0001 4400 0000 0003');
      expect(words).toContain('payments already made stay');
      const labels = await Promise.all(
        (await dialog.getAllHarnesses(MatButtonHarness)).map((each) => each.getText()),
      );
      expect(labels).toEqual(['Keep order', 'Cancel order']);
      backend.expectNone('/api/standing-orders/3');
    });

    it('opens one dialog however many times the button is pressed', async () => {
      await show([order()]);
      const cancel = page().querySelector<HTMLButtonElement>('.item button')!;

      cancel.click();
      cancel.click();
      await settle();

      const dialogs = await TestbedHarnessEnvironment.documentRootLoader(fixture).getAllHarnesses(
        MatDialogHarness,
      );
      expect(dialogs.length).toBe(1);
    });

    it('disables the button of every order while one is being cancelled', async () => {
      await show([order(), order({ id: 4 })]);
      const dialog = await pressCancel();

      await (await dialog.getHarness(MatButtonHarness.with({ text: 'Cancel order' }))).click();

      const buttons = Array.from(page().querySelectorAll<HTMLButtonElement>('.item button'));
      expect(buttons.length).toBe(2);
      expect(buttons.every((each) => each.disabled)).toBe(true);
      backend.expectOne('/api/standing-orders/3').flush(null, { status: 204, statusText: 'No Content' });
      await answerReload([order({ id: 4 })]);
      expect(page().querySelector<HTMLButtonElement>('.item button')!.disabled).toBe(false);
    });

    it('sends nothing when the customer keeps the order', async () => {
      await show([order()]);
      const dialog = await pressCancel();

      await (await dialog.getHarness(MatButtonHarness.with({ text: 'Keep order' }))).click();

      backend.expectNone('/api/standing-orders/3');
      expect(items().length).toBe(1);
    });

    it('deletes the order once the customer confirms, reads the list again and says so', async () => {
      await show([order()]);
      const dialog = await pressCancel();

      await (await dialog.getHarness(MatButtonHarness.with({ text: 'Cancel order' }))).click();
      const request = backend.expectOne('/api/standing-orders/3');
      expect(request.request.method).toBe('DELETE');
      request.flush(null, { status: 204, statusText: 'No Content' });
      await answerReload([]);

      expect(items()).toEqual([]);
      expect(await snackBarText()).toBe('Standing order cancelled.');
    });

    it('shows the detail of a refusal and reads the orders again', async () => {
      await show([order()]);
      const dialog = await pressCancel();

      await (await dialog.getHarness(MatButtonHarness.with({ text: 'Cancel order' }))).click();
      backend
        .expectOne('/api/standing-orders/3')
        .flush(
          { title: 'Forbidden', status: 403, detail: 'You may not access this resource' },
          { status: 403, statusText: 'Forbidden' },
        );
      await answerReload([order()]);

      expect(page().querySelector('[role="alert"]')?.textContent).toContain(
        'You may not access this resource',
      );
      expect(items().length).toBe(1);
    });
  });
});
