import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { StatementResponse } from './models';
import { StatementApi } from './statement-api';

const PENDING: StatementResponse = {
  id: 7,
  iban: 'ES8099990001450000000001',
  month: '2026-11',
  status: 'PENDING',
  openingBalance: null,
  closingBalance: null,
  totalIn: null,
  totalOut: null,
  movementCount: null,
  createdAt: '2026-12-06T10:00:00Z',
  readyAt: null,
};

describe('StatementApi', () => {
  let api: StatementApi;
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    api = TestBed.inject(StatementApi);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  it('asks for the statement of a month with the month in the query and no body', async () => {
    const answer = api.request('ES8099990001450000000001', '2026-11');

    const request = backend.expectOne(
      '/api/accounts/ES8099990001450000000001/statements?month=2026-11',
    );
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toBeNull();
    request.flush(PENDING, { status: 202, statusText: 'Accepted' });

    expect(await answer).toEqual(PENDING);
  });

  it('reads a statement by its id', async () => {
    const answer = api.get(7);

    const request = backend.expectOne('/api/statements/7');
    expect(request.request.method).toBe('GET');
    request.flush({ ...PENDING, status: 'READY' });

    expect((await answer).status).toBe('READY');
  });

  it('passes on the problem detail when the bank refuses', async () => {
    const answer = api.request('ES8099990001450000000001', '2027-01');

    backend
      .expectOne('/api/accounts/ES8099990001450000000001/statements?month=2027-01')
      .flush(
        { title: 'Invalid input', status: 400, detail: 'Month 2027-01 has not started yet' },
        { status: 400, statusText: 'Bad Request' },
      );

    await expect(answer).rejects.toMatchObject({
      status: 400,
      error: { detail: 'Month 2027-01 has not started yet' },
    });
  });
});
