import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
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

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'accounts', component: AccountList },
          { path: 'accounts/:iban', component: Blank },
        ]),
        provideHttpClient(),
        provideHttpClientTesting(),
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

  async function answer(body: object, init?: { status: number; statusText: string }) {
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

    expect(page().textContent).toContain('No accounts yet');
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
});
