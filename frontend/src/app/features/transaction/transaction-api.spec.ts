import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { TransactionResponse, TransferResponse } from './models';
import { TransactionApi } from './transaction-api';

const IBAN = 'ES8099990001450000000001';

const MOVEMENT: TransactionResponse = {
  id: 7,
  type: 'DEPOSIT',
  amount: 100,
  balanceAfter: 220.5,
  currency: 'EUR',
  counterpartyIban: null,
  description: 'Salary',
  createdAt: '2026-12-05T10:00:00Z',
};

describe('TransactionApi', () => {
  let api: TransactionApi;
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    api = TestBed.inject(TransactionApi);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  it.each([
    ['deposit', 'deposits'],
    ['withdraw', 'withdrawals'],
  ] as const)('posts a %s to its endpoint with the amount and description', async (method, path) => {
    const done = api[method](IBAN, { amount: 100, description: 'Salary' });

    const request = backend.expectOne(`/api/accounts/${IBAN}/${path}`);
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({ amount: 100, description: 'Salary' });
    request.flush(MOVEMENT, { status: 201, statusText: 'Created' });
    await expect(done).resolves.toEqual(MOVEMENT);
  });

  it('sends a transfer with its Idempotency-Key header', async () => {
    const transfer: TransferResponse = {
      id: 3,
      fromIban: IBAN,
      toIban: 'ES5399990001450000000002',
      amount: 20,
      currency: 'EUR',
      description: null,
      createdAt: '2026-12-05T10:00:00Z',
    };
    const done = api.transfer(
      { fromIban: IBAN, toIban: transfer.toIban, amount: 20 },
      '3f1c2a4e-8b7d-4c1e-9f2a-5d6e7f8a9b0c',
    );

    const request = backend.expectOne('/api/transfers');
    expect(request.request.method).toBe('POST');
    expect(request.request.headers.get('Idempotency-Key')).toBe(
      '3f1c2a4e-8b7d-4c1e-9f2a-5d6e7f8a9b0c',
    );
    expect(request.request.body).toEqual({ fromIban: IBAN, toIban: transfer.toIban, amount: 20 });
    request.flush(transfer, { status: 201, statusText: 'Created' });
    await expect(done).resolves.toEqual(transfer);
  });
});
