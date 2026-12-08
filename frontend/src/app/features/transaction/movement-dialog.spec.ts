import { HarnessLoader } from '@angular/cdk/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatButtonHarness } from '@angular/material/button/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatDialog } from '@angular/material/dialog';
import { MatDialogHarness } from '@angular/material/dialog/testing';
import { MatInputHarness } from '@angular/material/input/testing';
import { TransactionResponse } from './models';
import { MovementData, MovementDialog } from './movement-dialog';

@Component({ template: '' })
class Host {}

const IBAN = 'ES8099990001450000000001';

const DEPOSIT: TransactionResponse = {
  id: 7,
  type: 'DEPOSIT',
  amount: 100,
  balanceAfter: 220.5,
  currency: 'EUR',
  counterpartyIban: null,
  description: 'Salary',
  createdAt: '2026-12-05T10:00:00Z',
};

describe('MovementDialog', () => {
  let backend: HttpTestingController;
  let screen: HarnessLoader;
  let closedWith: TransactionResponse | undefined;
  let fixture: ComponentFixture<Host>;

  function open(kind: MovementData['kind'], balance?: number): void {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    });
    backend = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(Host);
    screen = TestbedHarnessEnvironment.documentRootLoader(fixture);
    closedWith = undefined;
    TestBed.inject(MatDialog)
      .open<MovementDialog, MovementData, TransactionResponse>(MovementDialog, {
        data: { iban: IBAN, currency: 'EUR', kind, balance },
      })
      .afterClosed()
      .subscribe((movement) => (closedWith = movement));
  }

  afterEach(() => backend.verify());

  // A response reaches the dialog through promises, and the view renders it on a later tick: one macrotask lets
  // the promises finish, then whenStable waits for the rendering they scheduled. A single tick alone raced on
  // a slow machine
  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
  }

  // The amount field is the app's own control, not a Material input: typed like a browser does
  async function fillIn(amount: string, description = ''): Promise<void> {
    const dialog = await screen.getHarness(MatDialogHarness);
    const input = document.querySelector<HTMLInputElement>('iv-amount-field input')!;
    input.value = amount;
    input.dispatchEvent(new Event('input'));
    input.dispatchEvent(new Event('blur'));
    await (
      await dialog.getHarness(MatInputHarness.with({ selector: '.description' }))
    ).setValue(description);
  }

  async function press(text: string): Promise<void> {
    const dialog = await screen.getHarness(MatDialogHarness);
    await (await dialog.getHarness(MatButtonHarness.with({ text }))).click();
  }

  async function dialogText(): Promise<string> {
    return (await (await screen.getHarness(MatDialogHarness)).host()).text();
  }

  it('deposits the amount as a number with its description and closes with the movement', async () => {
    open('deposit');
    await fillIn('100,00', 'Salary');

    await press('Deposit');
    const request = backend.expectOne(`/api/accounts/${IBAN}/deposits`);
    expect(request.request.body).toEqual({ amount: 100, description: 'Salary' });
    request.flush(DEPOSIT, { status: 201, statusText: 'Created' });
    await settle();

    expect(closedWith).toEqual(DEPOSIT);
  });

  it('stays open while the movement is being sent, so its result is never lost', async () => {
    open('deposit');
    await fillIn('100');

    await press('Deposit');
    const request = backend.expectOne(`/api/accounts/${IBAN}/deposits`);
    const dialog = await screen.getHarness(MatDialogHarness);
    expect(
      await (await dialog.getHarness(MatButtonHarness.with({ text: 'Cancel' }))).isDisabled(),
    ).toBe(true);
    await dialog.close();
    expect(await screen.getAllHarnesses(MatDialogHarness)).toHaveLength(1);

    request.flush(DEPOSIT, { status: 201, statusText: 'Created' });
    await settle();
    expect(closedWith).toEqual(DEPOSIT);
  });

  // A lost answer may still have moved the money: sending the same amount again uses the same key, so the bank
  // answers the first movement instead of making a second one. Another amount is another movement (#374)
  it('sends the same Idempotency-Key again after a lost answer, and a new one for another amount', async () => {
    open('deposit');
    await fillIn('100');
    await press('Deposit');
    const first = backend.expectOne(`/api/accounts/${IBAN}/deposits`);
    const key = first.request.headers.get('Idempotency-Key');
    first.flush(null, { status: 0, statusText: 'Unknown Error' });
    await settle();

    await press('Deposit');
    const again = backend.expectOne(`/api/accounts/${IBAN}/deposits`);
    expect(key).toBeTruthy();
    expect(again.request.headers.get('Idempotency-Key')).toBe(key);
    again.flush(null, { status: 0, statusText: 'Unknown Error' });
    await settle();

    await fillIn('120');
    await press('Deposit');
    const other = backend.expectOne(`/api/accounts/${IBAN}/deposits`);
    expect(other.request.headers.get('Idempotency-Key')).not.toBe(key);
    other.flush(DEPOSIT, { status: 201, statusText: 'Created' });
    await settle();
  });

  it('can be closed again once a refused movement is back', async () => {
    open('withdrawal');
    await fillIn('1000');

    await press('Withdraw');
    backend
      .expectOne(`/api/accounts/${IBAN}/withdrawals`)
      .flush(
        { title: 'Account not active', status: 409, detail: 'The account is frozen' },
        { status: 409, statusText: 'Conflict' },
      );
    await settle();
    await (await screen.getHarness(MatDialogHarness)).close();

    expect(await screen.getAllHarnesses(MatDialogHarness)).toHaveLength(0);
  });

  it('sends no description when the user leaves it empty', async () => {
    open('withdrawal');
    await fillIn('30');

    await press('Withdraw');
    const request = backend.expectOne(`/api/accounts/${IBAN}/withdrawals`);
    expect(request.request.body).toEqual({ amount: 30 });
    request.flush({ ...DEPOSIT, type: 'WITHDRAWAL' }, { status: 201, statusText: 'Created' });
  });

  it('refuses an amount with three decimals before sending it', async () => {
    open('deposit');
    await fillIn('10.005');

    await press('Deposit');

    backend.expectNone(`/api/accounts/${IBAN}/deposits`);
    expect(document.querySelector('iv-amount-field .error')?.textContent?.trim()).toBe(
      'Use at most 2 decimals.',
    );
  });

  it('shows the balance of the account under the amount', async () => {
    open('withdrawal', 70);

    expect(await dialogText()).toContain('Balance €70.00');
  });

  it('shows the detail and the balance when there is not enough money', async () => {
    open('withdrawal');
    await fillIn('1000');

    await press('Withdraw');
    backend.expectOne(`/api/accounts/${IBAN}/withdrawals`).flush(
      {
        title: 'Insufficient funds',
        status: 422,
        detail: `Account ${IBAN} does not have enough money for this movement`,
        balance: 70,
      },
      { status: 422, statusText: 'Unprocessable Content' },
    );
    await settle();

    const error = document.querySelector('iv-amount-field .error')?.textContent ?? '';
    expect(error).toContain('does not have enough money for this movement');
    expect(error).toContain('Balance: €70.00');
    expect(document.activeElement).toBe(document.querySelector('iv-amount-field input'));
    expect(document.querySelector('[role="alert"]')).toBeNull();
    expect(closedWith).toBeUndefined();
  });

  it('shows why the API refuses a movement on an account that is not active', async () => {
    open('deposit');
    await fillIn('10');

    await press('Deposit');
    backend
      .expectOne(`/api/accounts/${IBAN}/deposits`)
      .flush(
        { title: 'Account not active', status: 409, detail: 'The account is frozen' },
        { status: 409, statusText: 'Conflict' },
      );
    await settle();

    expect(document.querySelector('[role="alert"]')?.textContent).toContain(
      'The account is frozen',
    );
  });

  it('says it is depositing while the API answers', async () => {
    open('deposit');
    await fillIn('10');

    await press('Deposit');

    const submit = document.querySelector<HTMLButtonElement>('mat-dialog-actions [type="submit"]')!;
    expect(submit.textContent?.trim()).toBe('Depositing');
    expect(submit.getAttribute('aria-disabled')).toBe('true');
    backend
      .expectOne(`/api/accounts/${IBAN}/deposits`)
      .flush(DEPOSIT, { status: 201, statusText: 'Created' });
    await settle();
  });
});
