import { HarnessLoader } from '@angular/cdk/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { formatDate, registerLocaleData } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import localeGl from '@angular/common/locales/gl';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { clearTranslations, loadTranslations } from '@angular/localize';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatSelectHarness } from '@angular/material/select/testing';
import { AccountResponse } from '../account/models';
import { AccountStatement, recentMonths, STATEMENT_POLLING } from './account-statement';
import { StatementResponse } from './models';

const IBAN = 'ES8099990001450000000001';
const OTHER_IBAN = 'ES1099990001410000000002';
const ASK = (month: string) => `/api/accounts/${IBAN}/statements?month=${month}`;

const ACCOUNT: AccountResponse = {
  iban: IBAN,
  type: 'CHECKING',
  currency: 'EUR',
  balance: 886.45,
  status: 'ACTIVE',
  createdAt: '2026-10-01T10:00:00Z',
};

function pending(month: string): StatementResponse {
  return { id: 7, iban: IBAN, month, status: 'PENDING', createdAt: '2026-12-06T10:00:00Z' };
}

function ready(month: string): StatementResponse {
  return {
    ...pending(month),
    status: 'READY',
    openingBalance: 1000,
    closingBalance: 886.45,
    totalIn: 1850,
    totalOut: 1963.55,
    movementCount: 14,
    readyAt: '2026-12-06T10:00:02Z',
  };
}

describe('recentMonths', () => {
  afterEach(() => clearTranslations());

  it('starts with the month so far, then the eleven before it', () => {
    const months = recentMonths(new Date('2026-12-06T10:00:00Z'), 'en-US');

    expect(months).toHaveLength(12);
    expect(months[0]).toEqual({ value: '2026-12', label: 'December 2026, so far' });
    expect(months[1]).toEqual({ value: '2026-11', label: 'November 2026' });
    expect(months[11]).toEqual({ value: '2026-01', label: 'January 2026' });
  });

  it('goes back across the new year', () => {
    const months = recentMonths(new Date('2027-01-15T10:00:00Z'), 'en-US');

    expect(months[1]).toEqual({ value: '2026-12', label: 'December 2026' });
  });

  // The bank counts months in UTC and refuses one that has not started there. Around midnight on the
  // first day the browser's own month can be the next one, or still the one before
  it('counts the months in UTC, as the bank does', () => {
    const lastMinutesOfNovember = recentMonths(new Date('2026-11-30T23:30:00Z'), 'en-US');
    const firstMinutesOfDecember = recentMonths(new Date('2026-12-01T00:30:00Z'), 'en-US');

    expect(lastMinutesOfNovember[0]).toEqual({ value: '2026-11', label: 'November 2026, so far' });
    expect(firstMinutesOfDecember[0]).toEqual({ value: '2026-12', label: 'December 2026, so far' });
  });

  it('writes the months the way the language of the app does', () => {
    registerLocaleData(localeGl);
    loadTranslations({
      'statement.monthPattern': "MMMM 'de' y",
      'statement.soFar': '{$month}, ata hoxe',
    });
    const months = recentMonths(new Date('2026-12-06T10:00:00Z'), 'gl');

    expect(months[0].label).toBe('Decembro de 2026, ata hoxe');
    expect(months[1].label).toBe('Novembro de 2026');
  });
});

describe('AccountStatement', () => {
  let fixture: ComponentFixture<AccountStatement>;
  let backend: HttpTestingController;
  let loader: HarnessLoader;
  const lastMonth = recentMonths(new Date(), 'en-US')[1];

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        // No waiting between reads, and few of them, so a test follows the whole story at once
        { provide: STATEMENT_POLLING, useValue: { delayMs: 0, maxReads: 2 } },
      ],
    });
    backend = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(AccountStatement);
    fixture.componentRef.setInput('account', ACCOUNT);
    loader = TestbedHarnessEnvironment.loader(fixture);
    await fixture.whenStable();
  });

  afterEach(() => backend.verify());

  // jsdom has no layout, so it has no scrollIntoView either: the tests bring their own and watch it
  let scrolled: ReturnType<typeof vi.fn<HTMLElement['scrollIntoView']>>;
  beforeEach(() => {
    scrolled = vi.fn<HTMLElement['scrollIntoView']>();
    HTMLElement.prototype.scrollIntoView = scrolled;
  });
  afterEach(() => {
    delete (HTMLElement.prototype as Partial<HTMLElement>).scrollIntoView;
  });

  // Lets the page send its next request; whenStable would wait for the answer, so it comes only after
  // it. Two turns: the first lets an answer reach the page, which then starts its own timer to read again
  async function settle(): Promise<void> {
    for (let turn = 0; turn < 2; turn++) {
      await new Promise((resolve) => setTimeout(resolve));
    }
    TestBed.tick();
  }

  function page(): HTMLElement {
    return fixture.nativeElement;
  }

  // By its words; an icon's ligature, such as "receipt_long", comes before them
  function button(text: string): HTMLButtonElement {
    const found = Array.from(page().querySelectorAll<HTMLButtonElement>('button')).find(
      (candidate) => candidate.textContent?.trim().endsWith(text),
    );
    if (!found) {
      throw new Error(`No button "${text}"`);
    }
    return found;
  }

  // Each figure as "<term> <value>"
  function figures(): string[] {
    return Array.from(page().querySelectorAll('.figure')).map((row) =>
      [row.querySelector('dt'), row.querySelector('dd')]
        .map((cell) => (cell?.textContent ?? '').replace(/\s+/g, ' ').trim())
        .join(' '),
    );
  }

  async function ask(): Promise<void> {
    button('Get statement').click();
    await settle();
  }

  it('offers last month and asks for nothing until the customer does', async () => {
    const select = await loader.getHarness(MatSelectHarness);

    expect(await select.getValueText()).toBe(lastMonth.label);
    expect(page().querySelector('.result')?.textContent?.trim()).toBe('');
  });

  it('asks for the month, shows it is being built, and shows its figures once ready', async () => {
    await ask();
    backend
      .expectOne(ASK(lastMonth.value))
      .flush(pending(lastMonth.value), { status: 202, statusText: 'Accepted' });
    await settle();

    expect(page().textContent).toContain('Building the statement in the background');
    expect(page().querySelector('mat-progress-bar')).not.toBeNull();
    expect(button('Get statement').disabled).toBe(true);

    backend.expectOne('/api/statements/7').flush(ready(lastMonth.value));
    await settle();

    expect(page().querySelector('h3')?.textContent?.trim()).toBe(lastMonth.label);
    expect(figures()).toEqual([
      'Opening balance €1,000.00',
      'Money in +€1,850.00',
      'Money out −€1,963.55',
      'Closing balance €886.45',
      'Movements 14',
    ]);
    expect(page().textContent).toContain(
      `Built at ${formatDate('2026-12-06T10:00:02Z', 'HH:mm:ss', 'en-US')}`,
    );
    expect(page().querySelector('mat-progress-bar')).toBeNull();
    expect(button('Get statement').disabled).toBe(false);
  });

  // The section is the last of the page: without this, what it shows would appear below the screen
  it('scrolls the statement into view when it is asked for and again when it is ready', async () => {
    expect(scrolled).not.toHaveBeenCalled();

    await ask();
    backend.expectOne(ASK(lastMonth.value)).flush(pending(lastMonth.value));
    await settle();

    expect(scrolled).toHaveBeenCalledTimes(1);
    expect(scrolled).toHaveBeenLastCalledWith({ block: 'nearest' });
    expect(scrolled.mock.contexts[0]).toBe(page().querySelector('.result'));

    backend.expectOne('/api/statements/7').flush(pending(lastMonth.value));
    await settle();

    expect(scrolled).toHaveBeenCalledTimes(1);

    backend.expectOne('/api/statements/7').flush(ready(lastMonth.value));
    await settle();

    expect(scrolled).toHaveBeenCalledTimes(2);
  });

  it('reads the statement again while it is still pending', async () => {
    await ask();
    backend.expectOne(ASK(lastMonth.value)).flush(pending(lastMonth.value));
    await settle();
    backend.expectOne('/api/statements/7').flush(pending(lastMonth.value));
    await settle();
    backend.expectOne('/api/statements/7').flush(ready(lastMonth.value));
    await settle();

    expect(figures()).toHaveLength(5);
  });

  it('stops reading after a while and lets the customer check again', async () => {
    await ask();
    backend.expectOne(ASK(lastMonth.value)).flush(pending(lastMonth.value));
    await settle();
    backend.expectOne('/api/statements/7').flush(pending(lastMonth.value));
    await settle();
    backend.expectOne('/api/statements/7').flush(pending(lastMonth.value));
    await settle();

    expect(page().textContent).toContain('It is taking longer than usual');
    expect(page().querySelector('mat-progress-bar')).toBeNull();

    button('Check again').click();
    await settle();
    backend.expectOne('/api/statements/7').flush(ready(lastMonth.value));
    await settle();

    expect(figures()).toHaveLength(5);
  });

  it('asks for the month the customer chose', async () => {
    const twoMonthsAgo = recentMonths(new Date(), 'en-US')[2];
    await (await loader.getHarness(MatSelectHarness)).clickOptions({ text: twoMonthsAgo.label });

    await ask();
    backend.expectOne(ASK(twoMonthsAgo.value)).flush(ready(twoMonthsAgo.value));
    await settle();

    expect(page().querySelector('h3')?.textContent?.trim()).toBe(twoMonthsAgo.label);
  });

  it('shows the detail of the API when the bank refuses', async () => {
    await ask();
    backend
      .expectOne(ASK(lastMonth.value))
      .flush(
        { title: 'Forbidden', status: 403, detail: 'You may not access this resource' },
        { status: 403, statusText: 'Forbidden' },
      );
    await settle();

    expect(page().querySelector('[role="alert"]')?.textContent).toContain(
      'You may not access this resource',
    );
    expect(figures()).toEqual([]);
    expect(button('Get statement').disabled).toBe(false);
  });

  it('shows the problem when reading again fails, and lets the customer check again', async () => {
    await ask();
    backend.expectOne(ASK(lastMonth.value)).flush(pending(lastMonth.value));
    await settle();
    backend
      .expectOne('/api/statements/7')
      .flush(
        { title: 'Service Unavailable', status: 503, detail: 'Try again in a moment' },
        { status: 503, statusText: 'Service Unavailable' },
      );
    await settle();

    expect(page().querySelector('[role="alert"]')?.textContent).toContain('Try again in a moment');
    expect(page().textContent).not.toContain('It is taking longer than usual');

    button('Check again').click();
    await settle();
    backend.expectOne('/api/statements/7').flush(ready(lastMonth.value));
    await settle();

    expect(page().querySelector('[role="alert"]')).toBeNull();
    expect(figures()).toHaveLength(5);
  });

  it('starts again on another account, whatever the first one was waiting for', async () => {
    await ask();
    backend.expectOne(ASK(lastMonth.value)).flush(pending(lastMonth.value));
    await settle();
    const stillReading = backend.expectOne('/api/statements/7');

    fixture.componentRef.setInput('account', { ...ACCOUNT, iban: OTHER_IBAN });
    await settle();

    expect(button('Get statement').disabled).toBe(false);
    expect(page().querySelector('.result')?.textContent?.trim()).toBe('');

    stillReading.flush(ready(lastMonth.value));
    await settle();

    expect(figures()).toEqual([]);
    expect(button('Get statement').disabled).toBe(false);
  });

  it('says so when the statement could not be built', async () => {
    await ask();
    backend.expectOne(ASK(lastMonth.value)).flush(pending(lastMonth.value));
    await settle();
    backend.expectOne('/api/statements/7').flush({ ...pending(lastMonth.value), status: 'FAILED' });
    await settle();

    expect(page().querySelector('[role="alert"]')?.textContent).toContain(
      'The statement could not be built',
    );
  });
});
