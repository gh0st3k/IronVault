import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApplicationRef, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { AccountApi } from './account-api';
import { AccountResponse } from './models';

const ACCOUNT: AccountResponse = {
  iban: 'ES8099990001450000000001',
  type: 'CHECKING',
  currency: 'EUR',
  balance: 120.5,
  status: 'ACTIVE',
  createdAt: '2026-12-01T10:00:00Z',
};

describe('AccountApi', () => {
  let api: AccountApi;
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    api = TestBed.inject(AccountApi);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  it('reads the accounts of a customer, again when the customer changes', async () => {
    const customerId = signal('42');
    const accounts = TestBed.runInInjectionContext(() => api.accountsOf(customerId));
    TestBed.tick();

    backend.expectOne('/api/customers/42/accounts').flush([ACCOUNT]);
    await TestBed.inject(ApplicationRef).whenStable();
    expect(accounts.value()).toEqual([ACCOUNT]);

    customerId.set('7');
    TestBed.tick();
    backend.expectOne('/api/customers/7/accounts').flush([]);
  });

  it('asks for nothing until it knows whose accounts to read', () => {
    TestBed.runInInjectionContext(() => api.accountsOf(() => undefined));
    TestBed.tick();

    backend.expectNone(() => true);
  });

  it('reads one account by its IBAN', () => {
    TestBed.runInInjectionContext(() => api.account(() => ACCOUNT.iban));
    TestBed.tick();

    backend.expectOne(`/api/accounts/${ACCOUNT.iban}`).flush(ACCOUNT);
  });

  it('reads a page of customers with its page and size', () => {
    TestBed.runInInjectionContext(() => api.customers(() => ({ page: 2, size: 10 })));
    TestBed.tick();

    const request = backend.expectOne((r) => r.url === '/api/customers');
    expect(request.request.params.get('page')).toBe('2');
    expect(request.request.params.get('size')).toBe('10');
    request.flush({ content: [], page: { size: 10, number: 2, totalElements: 0, totalPages: 0 } });
  });

  it('opens an account with only the type and the currency', async () => {
    const opened = api.open('42', { type: 'SAVINGS', currency: 'USD' });

    const request = backend.expectOne('/api/customers/42/accounts');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({ type: 'SAVINGS', currency: 'USD' });
    request.flush(ACCOUNT, { status: 201, statusText: 'Created' });
    await expect(opened).resolves.toEqual(ACCOUNT);
  });

  it('closes an account by its IBAN', async () => {
    const closed = api.close(ACCOUNT.iban);

    const request = backend.expectOne(`/api/accounts/${ACCOUNT.iban}`);
    expect(request.request.method).toBe('DELETE');
    request.flush(null, { status: 204, statusText: 'No Content' });
    await expect(closed).resolves.toBeUndefined();
  });

  it('puts the new status of an account, and answers with the account', async () => {
    const frozen = api.changeStatus(ACCOUNT.iban, 'FROZEN');

    const request = backend.expectOne(`/api/accounts/${ACCOUNT.iban}/status`);
    expect(request.request.method).toBe('PUT');
    expect(request.request.body).toEqual({ status: 'FROZEN' });
    request.flush({ ...ACCOUNT, status: 'FROZEN' });
    await expect(frozen).resolves.toEqual({ ...ACCOUNT, status: 'FROZEN' });
  });
});
