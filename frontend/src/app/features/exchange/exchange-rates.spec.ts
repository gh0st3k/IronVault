import { formatDate } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { HarnessLoader } from '@angular/cdk/testing';
import { MatButtonToggleHarness } from '@angular/material/button-toggle/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { logInAs } from '../../../testing/log-in';
import { ExchangeRates } from './exchange-rates';
import { ExchangeRatesResponse } from './models';

const EUR_RATES: ExchangeRatesResponse = {
  base: 'EUR',
  rates: { USD: 1.0842, GBP: 0.8571 },
  fetchedAt: '2026-12-06T09:30:05Z',
};

describe('ExchangeRates', () => {
  let harness: RouterTestingHarness;
  let backend: HttpTestingController;
  let loader: HarnessLoader;

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: 'exchange', component: ExchangeRates }]),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
    backend = TestBed.inject(HttpTestingController);
    await logInAs(['CUSTOMER']);
    harness = await RouterTestingHarness.create('/exchange');
    loader = TestbedHarnessEnvironment.loader(harness.fixture);
  });

  afterEach(() => backend.verify());

  function page(): HTMLElement {
    return harness.fixture.nativeElement;
  }

  // Lets the resource send its request; whenStable would wait for the answer, so it comes only after it
  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    TestBed.tick();
  }

  async function answer(base: string, body: object, init?: { status: number; statusText: string }) {
    await settle();
    backend.expectOne(`/api/exchange-rates?base=${base}`).flush(body, init);
    await settle();
    await harness.fixture.whenStable();
  }

  // Each row as "<currency> <rate>", from its term and its value
  function rows(): string[] {
    return Array.from(page().querySelectorAll('.rate')).map((row) =>
      [row.querySelector('dt'), row.querySelector('dd')]
        .map((cell) => (cell?.textContent ?? '').replace(/\s+/g, ' ').trim())
        .join(' '),
    );
  }

  function button(text: string): HTMLButtonElement {
    const found = Array.from(page().querySelectorAll<HTMLButtonElement>('button')).find(
      (candidate) => candidate.textContent?.trim() === text,
    );
    if (!found) {
      throw new Error(`No button "${text}"`);
    }
    return found;
  }

  it('shows a progress bar while the rates load', async () => {
    await settle();

    expect(page().querySelector('mat-progress-bar')).not.toBeNull();
    backend.expectOne('/api/exchange-rates?base=EUR').flush(EUR_RATES);
  });

  it('shows what one euro buys by default, with four decimals and the time of the provider', async () => {
    await answer('EUR', EUR_RATES);

    expect(page().querySelector('h2')?.textContent?.trim()).toBe('1 EUR buys');
    expect(rows()).toEqual(['USD, US dollar 1.0842 USD', 'GBP, pound sterling 0.8571 GBP']);
    expect(page().textContent).toContain(formatDate(EUR_RATES.fetchedAt, 'HH:mm:ss', 'en-US'));
    expect(page().querySelector('mat-progress-bar')).toBeNull();
  });

  it('reads the rates of another base when it is chosen', async () => {
    await answer('EUR', EUR_RATES);

    // A click on the DOM: the harness would wait for the request it starts, which the test answers
    expect(
      await (await loader.getHarness(MatButtonToggleHarness.with({ text: 'EUR' }))).isChecked(),
    ).toBe(true);
    button('USD').click();
    await answer('USD', {
      base: 'USD',
      rates: { EUR: 0.9223, GBP: 0.7905 },
      fetchedAt: EUR_RATES.fetchedAt,
    });

    expect(rows()).toEqual(['EUR, euro 0.9223 EUR', 'GBP, pound sterling 0.7905 GBP']);
    expect(
      await (await loader.getHarness(MatButtonToggleHarness.with({ text: 'USD' }))).isChecked(),
    ).toBe(true);
  });

  it('says so when the provider gives no rates', async () => {
    await answer('EUR', { ...EUR_RATES, rates: {} });

    expect(rows()).toEqual([]);
    expect(page().textContent).toContain('The provider gave no rates for this currency.');
  });

  it('asks the bank again on refresh', async () => {
    await answer('EUR', EUR_RATES);

    button('Refresh').click();
    await answer('EUR', { ...EUR_RATES, rates: { USD: 1.085, GBP: 0.8571 } });

    expect(rows()[0]).toBe('USD, US dollar 1.0850 USD');
  });

  it('shows the problem when the provider does not answer, and tries again', async () => {
    await answer(
      'EUR',
      {
        status: 503,
        title: 'Service Unavailable',
        detail: 'Exchange rates are not available right now',
      },
      { status: 503, statusText: 'Service Unavailable' },
    );

    expect(page().querySelector('[role="alert"]')?.textContent).toContain(
      'Exchange rates are not available right now',
    );
    expect(rows()).toEqual([]);

    button('Try again').click();
    await answer('EUR', EUR_RATES);

    expect(page().querySelector('[role="alert"]')).toBeNull();
    expect(rows()).toHaveLength(2);
  });
});
