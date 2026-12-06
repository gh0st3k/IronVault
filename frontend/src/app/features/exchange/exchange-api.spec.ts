import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApplicationRef, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { AccountCurrency } from '../account/models';
import { ExchangeApi } from './exchange-api';
import { ExchangeRatesResponse } from './models';

const RATES: ExchangeRatesResponse = {
  base: 'EUR',
  rates: { USD: 1.0842, GBP: 0.8571 },
  fetchedAt: '2026-12-06T09:30:00Z',
};

describe('ExchangeApi', () => {
  let api: ExchangeApi;
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    api = TestBed.inject(ExchangeApi);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  it('reads the rates of the chosen base as a resource, again when the base changes', async () => {
    const base = signal<AccountCurrency>('EUR');
    const rates = TestBed.runInInjectionContext(() => api.ratesOf(base));
    TestBed.tick();

    backend.expectOne('/api/exchange-rates?base=EUR').flush(RATES);
    await TestBed.inject(ApplicationRef).whenStable();
    expect(rates.value()).toEqual(RATES);

    base.set('GBP');
    TestBed.tick();
    backend.expectOne('/api/exchange-rates?base=GBP').flush({ ...RATES, base: 'GBP' });
  });
});
