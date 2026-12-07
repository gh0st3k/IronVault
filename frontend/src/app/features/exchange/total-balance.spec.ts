import { formatDate } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { AccountResponse } from '../account/models';
import { TotalBalanceResponse } from './models';
import { TotalBalance } from './total-balance';

const EUR_URL = '/api/customers/42/total-balance?currency=EUR';
const USD_URL = '/api/customers/42/total-balance?currency=USD';

const IN_EUR: TotalBalanceResponse = { currency: 'EUR', total: 1234.5, accounts: 2, fetchedAt: null };
const IN_USD: TotalBalanceResponse = {
  currency: 'USD',
  total: 1338.44,
  accounts: 2,
  fetchedAt: '2026-12-06T09:30:05Z',
};
const UNAVAILABLE = { status: 503, statusText: 'Service Unavailable' };
const PROBLEM = {
  title: 'Service Unavailable',
  status: 503,
  detail: 'Exchange rates are not available right now',
};

function accounts(balance = 1000): AccountResponse[] {
  return [
    {
      iban: 'ES8099990001450000000001',
      type: 'CHECKING',
      currency: 'EUR',
      balance,
      status: 'ACTIVE',
      createdAt: '2026-12-01T10:00:00Z',
    },
  ];
}

describe('TotalBalance', () => {
  let fixture: ComponentFixture<TotalBalance>;
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    backend = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(TotalBalance);
    fixture.componentRef.setInput('customerId', '42');
    fixture.componentRef.setInput('accounts', accounts());
  });

  afterEach(() => backend.verify());

  // Lets the resource send its request; whenStable would wait for the answer, so it comes only after it
  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    TestBed.tick();
  }

  async function answer(url: string, body: object, init?: { status: number; statusText: string }) {
    await settle();
    backend.expectOne(url).flush(body, init);
    await settle();
    await fixture.whenStable();
  }

  function page(): HTMLElement {
    return fixture.nativeElement;
  }

  function text(): string {
    return (page().textContent ?? '').replace(/\s+/g, ' ').trim();
  }

  // The total on screen. The empty lines that keep its room while it loads are not it
  function total(): string | undefined {
    return page().querySelector('.total:not([aria-hidden])')?.textContent?.trim();
  }

  function emptyLines(): number {
    return page().querySelectorAll('.result [aria-hidden="true"]').length;
  }

  function bar(): Element | null {
    return page().querySelector('mat-progress-bar');
  }

  function alert(): Element | null {
    return page().querySelector('[role="alert"]');
  }

  function retry(): void {
    page().querySelector<HTMLButtonElement>('[role="alert"] button')!.click();
  }

  // A click on the DOM: a harness would wait for the request the click starts, which the test answers
  function choose(currency: string): void {
    const toggle = Array.from(page().querySelectorAll<HTMLButtonElement>('button')).find(
      (candidate) => candidate.textContent?.trim() === currency,
    );
    if (!toggle) {
      throw new Error(`No currency "${currency}"`);
    }
    toggle.click();
  }

  function chosen(): string | undefined {
    return page().querySelector('.mat-button-toggle-checked')?.textContent?.trim();
  }

  it('shows a progress bar while the first total loads', async () => {
    await settle();

    expect(bar()).not.toBeNull();
    expect(total()).toBeUndefined();
    backend.expectOne(EUR_URL).flush(IN_EUR);
  });

  it('keeps the room of the total with empty lines until the first one arrives', async () => {
    await settle();
    expect(emptyLines()).toBe(2);

    await answer(EUR_URL, IN_EUR);
    expect(emptyLines()).toBe(0);
    expect(page().querySelectorAll('.result p').length).toBe(2);
  });

  it('shows the total the bank answers, in euros at first, and how many accounts it adds up', async () => {
    await answer(EUR_URL, IN_EUR);

    expect(page().querySelector('h2')?.textContent?.trim()).toBe('Total balance');
    expect(total()).toBe('€1,234.50');
    expect(text()).toContain('Across 2 open accounts');
    expect(chosen()).toBe('EUR');
    expect(bar()).toBeNull();
  });

  it('says "account" when the bank adds up one', async () => {
    await answer(EUR_URL, { ...IN_EUR, accounts: 1 });

    expect(text()).toContain('Across 1 open account');
    expect(text()).not.toContain('accounts');
  });

  it('says nothing about rates when the bank converted nothing', async () => {
    await answer(EUR_URL, IN_EUR);

    expect(text()).not.toContain('rates');
  });

  it('says the time of the rates when the bank converted with them', async () => {
    await answer(EUR_URL, { ...IN_EUR, fetchedAt: IN_USD.fetchedAt });

    expect(text()).toContain(
      `Converted with the rates of ${formatDate(IN_USD.fetchedAt!, 'HH:mm:ss', 'en-US')}`,
    );
  });

  it('asks again in another currency and keeps the last total on screen meanwhile', async () => {
    await answer(EUR_URL, IN_EUR);

    choose('USD');
    await settle();

    expect(total()).toBe('€1,234.50');
    expect(bar()).not.toBeNull();
    expect(chosen()).toBe('USD');

    await answer(USD_URL, IN_USD);
    expect(total()).toBe('$1,338.44');
    expect(bar()).toBeNull();
  });

  it('asks again when the page hands over the accounts again, without a bar', async () => {
    await answer(EUR_URL, IN_EUR);

    fixture.componentRef.setInput('accounts', accounts(1025));
    await settle();

    expect(total()).toBe('€1,234.50');
    expect(bar()).toBeNull();

    await answer(EUR_URL, { ...IN_EUR, total: 1259.5 });
    expect(total()).toBe('€1,259.50');
  });

  it('keeps the chosen currency when the accounts change', async () => {
    await answer(EUR_URL, IN_EUR);
    choose('USD');
    await answer(USD_URL, IN_USD);

    fixture.componentRef.setInput('accounts', accounts(1025));

    await answer(USD_URL, { ...IN_USD, total: 1365.55 });
    expect(total()).toBe('$1,365.55');
  });

  it('shows the problem when the bank cannot convert, and tries again', async () => {
    await answer(EUR_URL, IN_EUR);
    choose('USD');
    await answer(
      USD_URL,
      { title: 'Service Unavailable', status: 503, detail: 'Exchange rates are not available right now' },
      UNAVAILABLE,
    );

    expect(page().querySelector('[role="alert"]')?.textContent).toContain(
      'Exchange rates are not available right now',
    );
    expect(total()).toBeUndefined();

    page().querySelector<HTMLButtonElement>('[role="alert"] button')!.click();
    await answer(USD_URL, IN_USD);
    expect(page().querySelector('[role="alert"]')).toBeNull();
    expect(total()).toBe('$1,338.44');
  });

  it('shows the problem when the first total cannot be read, and tries again with a bar', async () => {
    await answer(EUR_URL, PROBLEM, UNAVAILABLE);
    expect(alert()?.textContent).toContain('Exchange rates are not available right now');
    expect(bar()).toBeNull();

    retry();
    await settle();
    expect(bar()).not.toBeNull();

    await answer(EUR_URL, IN_EUR);
    expect(alert()).toBeNull();
    expect(total()).toBe('€1,234.50');
  });

  describe('when the total cannot be read again after the accounts changed', () => {
    beforeEach(async () => {
      await answer(EUR_URL, IN_EUR);
      fixture.componentRef.setInput('accounts', accounts(1025));
      await answer(EUR_URL, PROBLEM, UNAVAILABLE);
    });

    it('shows the problem instead of the total from before', () => {
      expect(alert()?.textContent).toContain('Exchange rates are not available right now');
      expect(total()).toBeUndefined();
      expect(emptyLines()).toBe(0);
    });

    it('shows a bar while it tries again', async () => {
      retry();
      await settle();

      expect(bar()).not.toBeNull();
      expect(alert()).not.toBeNull();
      await answer(EUR_URL, { ...IN_EUR, total: 1259.5 });
      expect(alert()).toBeNull();
      expect(bar()).toBeNull();
      expect(total()).toBe('€1,259.50');
    });

    it('does not bring the old total back while the next one loads', async () => {
      fixture.componentRef.setInput('accounts', accounts(1030));
      await settle();

      expect(alert()).toBeNull();
      expect(total()).toBeUndefined();
      expect(bar()).not.toBeNull();
      await answer(EUR_URL, { ...IN_EUR, total: 1264.5 });
      expect(total()).toBe('€1,264.50');
    });
  });

  it('drops the request on its way when the accounts change, and shows the answer of the new one', async () => {
    await settle();
    const first = backend.expectOne(EUR_URL);

    fixture.componentRef.setInput('accounts', accounts(1025));
    await answer(EUR_URL, { ...IN_EUR, total: 1259.5 });

    expect(first.cancelled).toBe(true);
    expect(total()).toBe('€1,259.50');
  });

  it('never shows the total of one customer for another', async () => {
    await answer(EUR_URL, IN_EUR);

    fixture.componentRef.setInput('customerId', '43');
    await settle();

    expect(total()).toBeUndefined();
    expect(bar()).not.toBeNull();
    backend.expectOne('/api/customers/43/total-balance?currency=EUR').flush({ ...IN_EUR, total: 7 });
    await settle();
    await fixture.whenStable();
    expect(total()).toBe('€7.00');
  });

  it('reads the whole result out, and says when it is being replaced', async () => {
    await answer(EUR_URL, IN_EUR);
    const result = page().querySelector('.result')!;
    expect(result.getAttribute('aria-live')).toBe('polite');
    expect(result.getAttribute('aria-atomic')).toBe('true');
    expect(result.getAttribute('aria-busy')).toBe('false');

    choose('USD');
    await settle();
    expect(result.getAttribute('aria-busy')).toBe('true');
    await answer(USD_URL, IN_USD);
    expect(result.getAttribute('aria-busy')).toBe('false');
  });

  it('goes back to a currency that needs no rates after a problem', async () => {
    await answer(EUR_URL, IN_EUR);
    choose('USD');
    await answer(USD_URL, { title: 'Service Unavailable', status: 503 }, UNAVAILABLE);

    choose('EUR');
    await answer(EUR_URL, IN_EUR);

    expect(page().querySelector('[role="alert"]')).toBeNull();
    expect(total()).toBe('€1,234.50');
  });
});
