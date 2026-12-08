import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { HistoryQuery, TransactionResponse, TransferResponse } from './models';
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
  ] as const)(
    'posts a %s to its endpoint with the amount, description and Idempotency-Key',
    async (method, path) => {
      const done = api[method](IBAN, { amount: 100, description: 'Salary' }, 'key-1');

      const request = backend.expectOne(`/api/accounts/${IBAN}/${path}`);
      expect(request.request.method).toBe('POST');
      expect(request.request.body).toEqual({ amount: 100, description: 'Salary' });
      expect(request.request.headers.get('Idempotency-Key')).toBe('key-1');
      request.flush(MOVEMENT, { status: 201, statusText: 'Created' });
      await expect(done).resolves.toEqual(MOVEMENT);
    },
  );

  describe('history', () => {
    function readHistory(query: HistoryQuery): void {
      TestBed.runInInjectionContext(() => api.history(() => query));
      TestBed.tick();
    }

    it('reads one page of the movements of an account', () => {
      readHistory({ iban: IBAN, page: 2, size: 50 });

      const request = backend.expectOne((r) => r.url === `/api/accounts/${IBAN}/transactions`);
      expect(request.request.params.get('page')).toBe('2');
      expect(request.request.params.get('size')).toBe('50');
      expect(request.request.params.has('type')).toBe(false);
      expect(request.request.params.has('description')).toBe(false);
      request.flush({
        content: [],
        page: { size: 50, number: 2, totalElements: 0, totalPages: 0 },
      });
    });

    it('sends the filters the user chose', () => {
      readHistory({ iban: IBAN, page: 0, size: 10, type: 'TRANSFER_OUT', description: 'rent' });

      const request = backend.expectOne((r) => r.url === `/api/accounts/${IBAN}/transactions`);
      expect(request.request.params.get('type')).toBe('TRANSFER_OUT');
      expect(request.request.params.get('description')).toBe('rent');
      request.flush({
        content: [],
        page: { size: 10, number: 0, totalElements: 0, totalPages: 0 },
      });
    });

    it('sends nothing until there is an account to read', () => {
      TestBed.runInInjectionContext(() => api.history(() => undefined));
      TestBed.tick();

      backend.expectNone(() => true);
    });
  });

  describe('feed', () => {
    it('reads the newest movements first, with no cursor', () => {
      TestBed.runInInjectionContext(() => api.feed(() => ({ iban: IBAN, limit: 10 })));
      TestBed.tick();

      const request = backend.expectOne((r) => r.url === `/api/accounts/${IBAN}/transactions/feed`);
      expect(request.request.params.get('limit')).toBe('10');
      expect(request.request.params.has('cursor')).toBe(false);
      request.flush({ data: [MOVEMENT], nextCursor: null });
    });

    it('reads the movements older than the cursor', () => {
      TestBed.runInInjectionContext(() => api.feed(() => ({ iban: IBAN, limit: 10, cursor: 41 })));
      TestBed.tick();

      const request = backend.expectOne((r) => r.url === `/api/accounts/${IBAN}/transactions/feed`);
      expect(request.request.params.get('cursor')).toBe('41');
      request.flush({ data: [], nextCursor: null });
    });
  });

  it('reads the newest page of the feed once, for a refresh', async () => {
    const read = api.latest(IBAN, 10);

    const request = backend.expectOne((r) => r.url === `/api/accounts/${IBAN}/transactions/feed`);
    expect(request.request.params.get('limit')).toBe('10');
    expect(request.request.params.has('cursor')).toBe(false);
    request.flush({ data: [MOVEMENT], nextCursor: null });
    expect((await read).data).toEqual([MOVEMENT]);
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
