import { HarnessLoader } from '@angular/cdk/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatButtonHarness } from '@angular/material/button/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatDialog } from '@angular/material/dialog';
import { MatDialogHarness } from '@angular/material/dialog/testing';
import { MatFormFieldHarness } from '@angular/material/form-field/testing';
import { MatInputHarness } from '@angular/material/input/testing';
import { MatSelectHarness } from '@angular/material/select/testing';
import { StandingOrderResponse } from './models';
import { StandingOrderData, StandingOrderDialog } from './standing-order-dialog';
import { TODAY } from './today';

@Component({ template: '' })
class Host {}

const IBAN = 'ES8099990001450000000001';
const BRUNO = 'ES8899990001440000000003';
const URL = `/api/accounts/${IBAN}/standing-orders`;

const ORDER: StandingOrderResponse = {
  id: 3,
  fromIban: IBAN,
  toIban: BRUNO,
  amount: 15,
  description: 'Gym',
  dayOfMonth: 7,
  nextRunOn: '2026-12-07',
  lastRunOn: null,
  lastStatus: null,
  cancelledAt: null,
  createdAt: '2026-12-07T09:00:00Z',
};

describe('StandingOrderDialog', () => {
  let backend: HttpTestingController;
  let screen: HarnessLoader;
  let closedWith: StandingOrderResponse | undefined;

  // Opens the dialog on a fixed day: 7 December 2026 unless the test says another
  function open(today = '2026-12-07T10:00:00Z'): void {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        { provide: TODAY, useValue: () => new Date(today) },
      ],
    });
    backend = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(Host);
    screen = TestbedHarnessEnvironment.documentRootLoader(fixture);
    closedWith = undefined;
    TestBed.inject(MatDialog)
      .open<StandingOrderDialog, StandingOrderData, StandingOrderResponse>(StandingOrderDialog, {
        data: { iban: IBAN, currency: 'EUR' },
      })
      .afterClosed()
      .subscribe((order) => (closedWith = order));
  }

  afterEach(() => backend.verify());

  async function dialog(): Promise<MatDialogHarness> {
    return screen.getHarness(MatDialogHarness);
  }

  // The amount field is the app's own control, not a Material input: typed like a browser does
  async function fillIn(toIban: string, amount: string, description = ''): Promise<void> {
    const inputs = await dialog();
    await (
      await inputs.getHarness(MatInputHarness.with({ selector: '.to-iban input' }))
    ).setValue(toIban);
    const amountInput = document.querySelector<HTMLInputElement>('iv-amount-field input')!;
    amountInput.value = amount;
    amountInput.dispatchEvent(new Event('input'));
    amountInput.dispatchEvent(new Event('blur'));
    await (
      await inputs.getHarness(MatInputHarness.with({ selector: '.description' }))
    ).setValue(description);
  }

  async function chooseDay(day: string): Promise<void> {
    const select = await (await dialog()).getHarness(MatSelectHarness);
    await select.clickOptions({ text: day });
  }

  async function press(text: string): Promise<void> {
    await (await (await dialog()).getHarness(MatButtonHarness.with({ text }))).click();
  }

  async function dialogText(): Promise<string> {
    return (await (await dialog()).host()).text();
  }

  async function errorsOf(label: string): Promise<string[]> {
    const field = await screen.getHarness(MatFormFieldHarness.with({ floatingLabelText: label }));
    return field.getTextErrors();
  }

  function amountError(): string | undefined {
    return document.querySelector('iv-amount-field .error')?.textContent?.trim();
  }

  it('sets up the order as the API expects it and closes with the order', async () => {
    open();
    await fillIn('es88 9999 0001 4400 0000 0003', '15,00', ' Gym ');
    await chooseDay('9');

    await press('Set up');
    const request = backend.expectOne(URL);
    expect(request.request.body).toEqual({
      toIban: BRUNO,
      amount: 15,
      description: 'Gym',
      dayOfMonth: 9,
    });
    request.flush(ORDER, { status: 201, statusText: 'Created' });
    await new Promise((resolve) => setTimeout(resolve));

    expect(closedWith).toEqual(ORDER);
  });

  it('starts on the day it is today and says that the first payment comes within a minute', async () => {
    open('2026-12-07T10:00:00Z');

    const select = await (await dialog()).getHarness(MatSelectHarness);
    expect(await select.getValueText()).toBe('7');
    expect(await dialogText()).toContain('That is today');

    await chooseDay('8');
    expect(await dialogText()).not.toContain('That is today');
    expect(await dialogText()).toContain('on that day, every month');
  });

  // Half an hour either side of midnight in UTC: on a machine that is not set to UTC, the browser's
  // own day differs from the bank's at one of the two instants
  it.each([
    ['2026-12-07T23:30:00Z', '7'],
    ['2026-12-08T00:30:00Z', '8'],
  ])('counts today in UTC, like the bank: at %s it is day %s', async (now, day) => {
    open(now);

    const select = await (await dialog()).getHarness(MatSelectHarness);
    expect(await select.getValueText()).toBe(day);
  });

  it('starts on the 1st after the 28th, a day no order can have', async () => {
    open('2026-12-30T10:00:00Z');

    const select = await (await dialog()).getHarness(MatSelectHarness);
    expect(await select.getValueText()).toBe('1');
    expect(await dialogText()).not.toContain('That is today');
  });

  it('sends no description when the user leaves it empty', async () => {
    open();
    await fillIn(BRUNO, '15');

    await press('Set up');
    const request = backend.expectOne(URL);
    expect(request.request.body).toEqual({ toIban: BRUNO, amount: 15, dayOfMonth: 7 });
    request.flush(ORDER, { status: 201, statusText: 'Created' });
  });

  it('refuses a destination that does not look like an IBAN before sending it', async () => {
    open();
    await fillIn('Bruno', '15');

    await press('Set up');

    backend.expectNone(URL);
    expect(await errorsOf('To IBAN')).toEqual([
      'Enter an IBAN such as ES91 2100 0418 4502 0005 1332.',
    ]);
  });

  it('refuses the account that pays as the destination', async () => {
    open();
    await fillIn('ES80 9999 0001 4500 0000 0001', '15');

    await press('Set up');

    backend.expectNone(URL);
    expect(await errorsOf('To IBAN')).toEqual(['Choose an account other than the one that pays.']);
  });

  it('refuses an amount with three decimals before sending it', async () => {
    open();
    await fillIn(BRUNO, '10.005');

    await press('Set up');

    backend.expectNone(URL);
    expect(amountError()).toBe('Use at most 2 decimals.');
  });

  it('refuses an IBAN with a wrong check digit before sending it', async () => {
    open();
    await fillIn('ES27 9999 0001 4500 0000 0003', '15');

    await press('Set up');

    backend.expectNone(URL);
    expect(await errorsOf('To IBAN')).toEqual(['This IBAN is not valid. Check each character.']);
  });

  it('puts the fields the API refuses under each field', async () => {
    open();
    await fillIn(BRUNO, '15');

    await press('Set up');
    backend.expectOne(URL).flush(
      {
        title: 'Bad Request',
        status: 400,
        detail: 'Some fields are not valid',
        errors: { amount: 'Amount must be at most 999999999.99' },
      },
      { status: 400, statusText: 'Bad Request' },
    );
    await new Promise((resolve) => setTimeout(resolve));

    expect(amountError()).toBe('Amount must be at most 999999999.99');
  });

  it('says it is setting the order up while the API answers', async () => {
    open();
    await fillIn(BRUNO, '15');

    await press('Set up');

    const submit = document.querySelector('mat-dialog-actions [type="submit"]')!;
    expect(submit.textContent?.trim()).toBe('Setting up');
    expect(submit.getAttribute('aria-disabled')).toBe('true');
    backend.expectOne(URL).flush(ORDER, { status: 201, statusText: 'Created' });
    await new Promise((resolve) => setTimeout(resolve));
  });

  it('shows why the API refuses the order and stays open', async () => {
    open();
    await fillIn(BRUNO, '15');

    await press('Set up');
    backend
      .expectOne(URL)
      .flush(
        { title: 'Bad Request', status: 400, detail: `Destination IBAN ${BRUNO} is not valid` },
        { status: 400, statusText: 'Bad Request' },
      );
    await new Promise((resolve) => setTimeout(resolve));

    expect(await dialogText()).toContain(`Destination IBAN ${BRUNO} is not valid`);
    expect(closedWith).toBeUndefined();
    expect(await screen.getAllHarnesses(MatDialogHarness)).toHaveLength(1);
  });

  it('stays open while the order is being sent, so its result is never lost', async () => {
    open();
    await fillIn(BRUNO, '15');

    await press('Set up');
    const request = backend.expectOne(URL);
    expect(
      await (await (await dialog()).getHarness(MatButtonHarness.with({ text: 'Cancel' }))).isDisabled(),
    ).toBe(true);
    await (await dialog()).close();
    expect(await screen.getAllHarnesses(MatDialogHarness)).toHaveLength(1);

    request.flush(ORDER, { status: 201, statusText: 'Created' });
    await new Promise((resolve) => setTimeout(resolve));
    expect(closedWith).toEqual(ORDER);
  });
});
