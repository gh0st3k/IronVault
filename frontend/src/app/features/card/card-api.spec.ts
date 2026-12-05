import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApplicationRef, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { CardApi } from './card-api';
import { CardResponse } from './models';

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
});
