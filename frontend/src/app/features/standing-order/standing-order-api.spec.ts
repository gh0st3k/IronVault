import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApplicationRef, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { StandingOrderResponse } from './models';
import { StandingOrderApi } from './standing-order-api';

const IBAN = 'ES8099990001450000000001';

const ORDER: StandingOrderResponse = {
  id: 3,
  fromIban: IBAN,
  toIban: 'ES8899990001440000000003',
  amount: 15,
  description: 'Gym',
  dayOfMonth: 7,
  nextRunOn: '2026-12-07',
  lastRunOn: null,
  lastStatus: null,
  cancelledAt: null,
  createdAt: '2026-12-07T09:00:00Z',
};

describe('StandingOrderApi', () => {
  let api: StandingOrderApi;
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    api = TestBed.inject(StandingOrderApi);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  it('reads the orders of an account as a resource, again when the account changes', async () => {
    const iban = signal<string | undefined>(IBAN);
    const orders = TestBed.runInInjectionContext(() => api.ordersOf(iban));
    TestBed.tick();

    backend.expectOne(`/api/accounts/${IBAN}/standing-orders`).flush([ORDER]);
    await TestBed.inject(ApplicationRef).whenStable();
    expect(orders.value()).toEqual([ORDER]);

    iban.set('ES2799990001450000000003');
    TestBed.tick();
    backend.expectOne('/api/accounts/ES2799990001450000000003/standing-orders').flush([]);
  });

  it('asks for nothing while there is no account', () => {
    TestBed.runInInjectionContext(() => api.ordersOf(() => undefined));
    TestBed.tick();

    backend.expectNone(() => true);
  });

  it('sets up an order with a POST under its account', async () => {
    const created = api.create(IBAN, {
      toIban: 'ES8899990001440000000003',
      amount: 15,
      description: 'Gym',
      dayOfMonth: 7,
    });

    const request = backend.expectOne(`/api/accounts/${IBAN}/standing-orders`);
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({
      toIban: 'ES8899990001440000000003',
      amount: 15,
      description: 'Gym',
      dayOfMonth: 7,
    });
    request.flush(ORDER, { status: 201, statusText: 'Created' });
    await expect(created).resolves.toEqual(ORDER);
  });

  it('cancels an order with a DELETE on its own id', async () => {
    const cancelled = api.cancel(3);

    const request = backend.expectOne('/api/standing-orders/3');
    expect(request.request.method).toBe('DELETE');
    request.flush(null, { status: 204, statusText: 'No Content' });
    await expect(cancelled).resolves.toBeNull();
  });

  it('passes the refusal of the API on to the caller', async () => {
    const created = api.create(IBAN, { toIban: 'ES00', amount: 15, dayOfMonth: 7 });

    backend
      .expectOne(`/api/accounts/${IBAN}/standing-orders`)
      .flush(
        { status: 400, detail: 'Destination IBAN ES00 is not valid' },
        { status: 400, statusText: 'Bad Request' },
      );

    await expect(created).rejects.toMatchObject({ status: 400 });
  });
});
