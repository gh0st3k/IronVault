import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { logInAs } from '../../../testing/log-in';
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

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'accounts', component: List },
          { path: 'accounts/:iban', component: AccountDetail },
        ]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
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

  async function answer(body: object, init?: { status: number; statusText: string }) {
    await settle();
    backend.expectOne(`/api/accounts/${IBAN}`).flush(body, init);
    await harness.fixture.whenStable();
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
});
