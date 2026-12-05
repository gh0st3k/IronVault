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

  function open(kind: MovementData['kind']): void {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    });
    backend = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(Host);
    screen = TestbedHarnessEnvironment.documentRootLoader(fixture);
    closedWith = undefined;
    TestBed.inject(MatDialog)
      .open<MovementDialog, MovementData, TransactionResponse>(MovementDialog, {
        data: { iban: IBAN, currency: 'EUR', kind },
      })
      .afterClosed()
      .subscribe((movement) => (closedWith = movement));
  }

  afterEach(() => backend.verify());

  async function fillIn(amount: string, description = ''): Promise<void> {
    const dialog = await screen.getHarness(MatDialogHarness);
    await (await dialog.getHarness(MatInputHarness.with({ selector: '.amount' }))).setValue(
      amount,
    );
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
    await new Promise((resolve) => setTimeout(resolve));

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
    await new Promise((resolve) => setTimeout(resolve));
    expect(closedWith).toEqual(DEPOSIT);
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
    await new Promise((resolve) => setTimeout(resolve));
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
    const field = await screen.getHarness(MatFormFieldHarness.with({ floatingLabelText: 'Amount' }));
    expect(await field.getTextErrors()).toEqual(['Use at most 2 decimals.']);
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
    await new Promise((resolve) => setTimeout(resolve));

    const text = await dialogText();
    expect(text).toContain('does not have enough money for this movement');
    expect(text).toContain('Balance: €70.00');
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
    await new Promise((resolve) => setTimeout(resolve));

    expect(await dialogText()).toContain('The account is frozen');
  });
});
