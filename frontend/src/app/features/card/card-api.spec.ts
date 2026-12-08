import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApplicationRef, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { CardApi } from './card-api';
import { CardResponse, DailyLimitResponse } from './models';

const IBAN = 'ES8099990001450000000001';

const CARD: CardResponse = {
  id: 5,
  maskedNumber: '**** **** **** 5678',
  expiry: '12/30',
  type: 'DEBIT',
  status: 'ACTIVE',
  dailyLimit: 600,
  accountIban: IBAN,
};

const LIMIT: DailyLimitResponse = {
  cardId: 5,
  dailyLimit: 600,
  paidToday: 25.5,
  left: 574.5,
  currency: 'EUR',
  day: '2026-12-08',
};

describe('CardApi', () => {
  let api: CardApi;
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    api = TestBed.inject(CardApi);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  it('reads the cards of an account as a resource, again when the account changes', async () => {
    const iban = signal<string | undefined>(IBAN);
    const cards = TestBed.runInInjectionContext(() => api.cardsOf(iban));
    TestBed.tick();

    backend.expectOne(`/api/accounts/${IBAN}/cards`).flush([CARD]);
    await TestBed.inject(ApplicationRef).whenStable();
    expect(cards.value()).toEqual([CARD]);

    iban.set('ES2799990001450000000003');
    TestBed.tick();
    backend.expectOne('/api/accounts/ES2799990001450000000003/cards').flush([]);
  });

  it('asks for nothing while there is no account', () => {
    TestBed.runInInjectionContext(() => api.cardsOf(() => undefined));
    TestBed.tick();

    backend.expectNone(() => true);
  });

  it('lists the cards of an account as a promise', async () => {
    const list = api.listOf(IBAN);

    backend.expectOne(`/api/accounts/${IBAN}/cards`).flush([CARD]);

    await expect(list).resolves.toEqual([CARD]);
  });

  it('issues a card with a POST that has no body', async () => {
    const issued = api.issue(IBAN);

    const request = backend.expectOne(`/api/accounts/${IBAN}/cards`);
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toBeNull();
    request.flush(CARD, { status: 201, statusText: 'Created' });
    await expect(issued).resolves.toEqual(CARD);
  });

  it('changes the status of a card with a PUT of the new status', async () => {
    const changed = api.changeStatus(5, 'BLOCKED');

    const request = backend.expectOne('/api/cards/5/status');
    expect(request.request.method).toBe('PUT');
    expect(request.request.body).toEqual({ status: 'BLOCKED' });
    request.flush({ ...CARD, status: 'BLOCKED' });
    await expect(changed).resolves.toEqual({ ...CARD, status: 'BLOCKED' });
  });

  it('reads one card as a resource, again when the id changes', async () => {
    const id = signal<number | undefined>(5);
    const card = TestBed.runInInjectionContext(() => api.get(id));
    TestBed.tick();

    backend.expectOne('/api/cards/5').flush(CARD);
    await TestBed.inject(ApplicationRef).whenStable();
    expect(card.value()).toEqual(CARD);

    id.set(6);
    TestBed.tick();
    backend.expectOne('/api/cards/6').flush({ ...CARD, id: 6 });
  });

  it('reads the daily limit of a card as a resource', async () => {
    const limit = TestBed.runInInjectionContext(() => api.dailyLimit(() => 5));
    TestBed.tick();

    backend.expectOne('/api/cards/5/daily-limit').flush(LIMIT);
    await TestBed.inject(ApplicationRef).whenStable();
    expect(limit.value()).toEqual(LIMIT);
  });

  it('asks for nothing while there is no card id', () => {
    TestBed.runInInjectionContext(() => {
      api.get(() => undefined);
      api.dailyLimit(() => undefined);
    });
    TestBed.tick();

    backend.expectNone(() => true);
  });
});
