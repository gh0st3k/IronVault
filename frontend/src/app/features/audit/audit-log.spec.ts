import { BreakpointObserver } from '@angular/cdk/layout';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatPaginatorHarness } from '@angular/material/paginator/testing';
import { of } from 'rxjs';
import { eventually } from '../../../testing/fake-stream';
import { Paged } from '../../shared/paged';
import { AUDIT_LOG_POLLING, AuditLog } from './audit-log';
import { AuditEntryResponse } from './models';

const ANA = 'ES8099990001450000000001';
const BRUNO = 'ES8899990001440000000003';
// Short, so a test that waits for the page to be read again takes milliseconds
const DELAY_MS = 10;

function entry(overrides: Partial<AuditEntryResponse> = {}): AuditEntryResponse {
  return {
    id: 9,
    transferId: 4,
    fromIban: ANA,
    toIban: BRUNO,
    amount: 25,
    currency: 'EUR',
    completedAt: '2026-12-07T10:00:00.120Z',
    recordedAt: '2026-12-07T10:00:00.180Z',
    ...overrides,
  };
}

function pageOf(
  content: AuditEntryResponse[],
  number = 0,
  totalElements = content.length,
): Paged<AuditEntryResponse> {
  return {
    content,
    page: { size: 20, number, totalElements, totalPages: Math.ceil(totalElements / 20) },
  };
}

describe('AuditLog', () => {
  let fixture: ComponentFixture<AuditLog>;
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        // Far away, so the tests that are not about it never see the page read itself again
        { provide: AUDIT_LOG_POLLING, useValue: { delayMs: 60_000 } },
      ],
    });
  });

  afterEach(() => backend.verify());

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    TestBed.tick();
  }

  function page(): HTMLElement {
    return fixture.nativeElement;
  }

  function rows(): string[] {
    return Array.from(page().querySelectorAll('tr.entry')).map((row) =>
      (row.textContent ?? '').replace(/\s+/g, ' ').trim(),
    );
  }

  // Answers the request for a page of the log, checking which page it asks for
  async function answer(
    pageNumber: number,
    body: object,
    init?: { status: number; statusText: string },
  ) {
    await settle();
    const request = backend.expectOne((r) => r.url === '/api/audit-log');
    expect(request.request.params.get('page')).toBe(String(pageNumber));
    expect(request.request.params.get('size')).toBe('20');
    request.flush(body, init);
    await fixture.whenStable();
  }

  async function show(body: object, init?: { status: number; statusText: string }): Promise<void> {
    backend = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(AuditLog);
    await answer(0, body, init);
  }

  const UNAVAILABLE = { status: 503, statusText: 'Service Unavailable' };
  const PROBLEM = { title: 'Service Unavailable', status: 503, detail: 'Try again in a moment' };

  function alert(): Element | null {
    return page().querySelector('[role="alert"]');
  }

  // The paginator's own line, "1 – 20 of 41": Material marks it as a status that is read out
  function range(): Element | null {
    return page().querySelector('.mat-mdc-paginator-range-label');
  }

  function press(control: 'next' | 'previous'): void {
    // Pressed in the DOM: the harness would wait for the request this press starts
    page().querySelector<HTMLButtonElement>(`.mat-mdc-paginator-navigation-${control}`)!.click();
  }

  // Long enough for the page to ask again, when it is going to
  async function waitForNextRead(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve, DELAY_MS * 4));
    TestBed.tick();
  }

  it('shows a progress bar while the log loads', async () => {
    backend = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(AuditLog);
    await settle();

    expect(page().querySelector('mat-progress-bar')).not.toBeNull();
    backend.expectOne((r) => r.url === '/api/audit-log');
  });

  it('shows each transfer: when it was recorded, its number, both accounts and the amount', async () => {
    await show(pageOf([entry(), entry({ id: 8, transferId: 3, amount: 1250.5, currency: 'USD' })]));

    expect(rows().length).toBe(2);
    expect(rows()[0]).toContain('Dec 7, 2026');
    expect(rows()[0]).toContain('#4');
    expect(rows()[0]).toContain('ES80 9999 0001 4500 0000 0001');
    expect(rows()[0]).toContain('ES88 9999 0001 4400 0000 0003');
    expect(rows()[0]).toContain('€25.00');
    expect(rows()[1]).toContain('#3');
    expect(rows()[1]).toContain('$1,250.50');
    expect(page().querySelector('mat-progress-bar')).toBeNull();
  });

  it('says so when no transfer was made yet', async () => {
    await show(pageOf([]));

    expect(page().querySelector('.empty')?.textContent).toContain('No transfers yet');
    expect(rows()).toEqual([]);
    expect(page().querySelector('mat-paginator')).toBeNull();
  });

  it('shows the problem the API answers when the log cannot be read, and tries again', async () => {
    await show(
      { title: 'Forbidden', status: 403, detail: 'You may not access this resource' },
      { status: 403, statusText: 'Forbidden' },
    );

    expect(page().querySelector('[role="alert"]')?.textContent).toContain(
      'You may not access this resource',
    );
    page().querySelector<HTMLButtonElement>('[role="alert"] button')!.click();
    await answer(0, pageOf([entry()]));
    expect(rows().length).toBe(1);
  });

  it('asks for the next page, and keeps the one on screen until it arrives', async () => {
    await show(pageOf([entry()], 0, 41));
    const paginator =
      await TestbedHarnessEnvironment.loader(fixture).getHarness(MatPaginatorHarness);
    expect(await paginator.getRangeLabel()).toBe('1 – 20 of 41');

    press('next');
    await settle();

    expect(rows().length).toBe(1);
    expect(page().querySelector('mat-progress-bar')).not.toBeNull();
    await answer(1, pageOf([entry({ id: 2, transferId: 1 })], 1, 41));
    expect(rows()[0]).toContain('#1');
    expect(await paginator.getRangeLabel()).toBe('21 – 40 of 41');
  });

  describe('kept up to date', () => {
    beforeEach(() =>
      TestBed.overrideProvider(AUDIT_LOG_POLLING, { useValue: { delayMs: DELAY_MS } }),
    );

    // The page would go on reading for ever: each test ends it before the requests are checked
    afterEach(() => fixture.destroy());

    it('reads the first page again by itself, and a new transfer appears at the top', async () => {
      await show(pageOf([entry()]));
      const line = range();
      expect(line?.textContent?.trim()).toBe('1 – 1 of 1');

      await waitForNextRead();
      const again = backend.expectOne((r) => r.url === '/api/audit-log');
      expect(again.request.params.get('page')).toBe('0');
      again.flush(pageOf([entry({ id: 10, transferId: 5 }), entry()]));
      await fixture.whenStable();

      expect(rows().length).toBe(2);
      expect(rows()[0]).toContain('#5');
      // The same element says the new count, which is what a screen reader announces
      expect(range()).toBe(line);
      expect(line?.textContent?.trim()).toBe('1 – 2 of 2');
    });

    it('shows no progress bar and keeps its rows while it reads again', async () => {
      await show(pageOf([entry()]));
      await waitForNextRead();
      const again = backend.expectOne((r) => r.url === '/api/audit-log');

      expect(page().querySelector('mat-progress-bar')).toBeNull();
      expect(rows().length).toBe(1);
      again.flush(pageOf([entry()]));
    });

    it('goes on reading after each answer', async () => {
      await show(pageOf([entry()]));

      for (let read = 0; read < 3; read++) {
        await waitForNextRead();
        backend.expectOne((r) => r.url === '/api/audit-log').flush(pageOf([entry()]));
        await fixture.whenStable();
      }
      expect(rows().length).toBe(1);
    });

    it('does not read another page again by itself', async () => {
      await show(pageOf([entry()], 0, 41));
      press('next');
      await answer(1, pageOf([entry({ id: 2, transferId: 1 })], 1, 41));

      await waitForNextRead();

      backend.expectNone((r) => r.url === '/api/audit-log');
    });

    it('reads no page again once the page is turned, even with a read on its way', async () => {
      await show(pageOf([entry()], 0, 41));
      await waitForNextRead();
      const onItsWay = backend.expectOne((r) => r.url === '/api/audit-log');

      press('next');
      await answer(1, pageOf([entry({ id: 2, transferId: 1 })], 1, 41));

      expect(onItsWay.cancelled).toBe(true);
      expect(rows()[0]).toContain('#1');
      await waitForNextRead();
      backend.expectNone((r) => r.url === '/api/audit-log');
    });

    it('starts reading again when the administrator comes back to the first page', async () => {
      await show(pageOf([entry()], 0, 41));
      press('next');
      await answer(1, pageOf([entry({ id: 2, transferId: 1 })], 1, 41));

      press('previous');
      await answer(0, pageOf([entry()], 0, 41));
      await waitForNextRead();

      const again = backend.expectOne((r) => r.url === '/api/audit-log');
      expect(again.request.params.get('page')).toBe('0');
      again.flush(pageOf([entry()], 0, 41));
    });

    it('reads again with the page size the administrator chose', async () => {
      await show(pageOf([entry()], 0, 41));
      const paginator =
        await TestbedHarnessEnvironment.loader(fixture).getHarness(MatPaginatorHarness);
      const fifty = {
        content: [entry()],
        page: { size: 50, number: 0, totalElements: 41, totalPages: 1 },
      };

      // Not awaited yet: the harness waits for the request this choice starts, answered below
      const choosing = paginator.setPageSize(50);
      await eventually(() =>
        backend
          .expectOne((r) => r.url === '/api/audit-log' && r.params.get('size') === '50')
          .flush(fifty),
      );
      await choosing;
      await waitForNextRead();

      const again = backend.expectOne((r) => r.url === '/api/audit-log');
      expect(again.request.params.get('size')).toBe('50');
      expect(again.request.params.get('page')).toBe('0');
      again.flush(fifty);
    });

    it('keeps the rows under the problem when one of its reads fails, and tries again by itself', async () => {
      await show(pageOf([entry()]));
      await waitForNextRead();
      backend.expectOne((r) => r.url === '/api/audit-log').flush(PROBLEM, UNAVAILABLE);
      await fixture.whenStable();

      expect(alert()?.textContent).toContain('Try again in a moment');
      expect(rows().length).toBe(1);
      expect(page().querySelector('mat-paginator')).not.toBeNull();

      await waitForNextRead();
      const again = backend.expectOne((r) => r.url === '/api/audit-log');
      // No bar for a read nobody asked for
      expect(page().querySelector('mat-progress-bar')).toBeNull();
      again.flush(pageOf([entry({ id: 10, transferId: 5 }), entry()]));
      await fixture.whenStable();

      expect(alert()).toBeNull();
      expect(rows().length).toBe(2);
    });

    it('tries again by itself when the first read fails', async () => {
      await show(PROBLEM, UNAVAILABLE);
      expect(alert()?.textContent).toContain('Try again in a moment');
      expect(rows()).toEqual([]);

      await waitForNextRead();
      backend.expectOne((r) => r.url === '/api/audit-log').flush(pageOf([entry()]));
      await fixture.whenStable();

      expect(alert()).toBeNull();
      expect(rows().length).toBe(1);
    });

    describe('while the tab is hidden', () => {
      let hidden: boolean;

      // The tick lets the page act on the news at once, before the read it had already set a
      // timer for
      function setHidden(value: boolean): void {
        hidden = value;
        document.dispatchEvent(new Event('visibilitychange'));
        TestBed.tick();
      }

      beforeEach(() => {
        hidden = false;
        Object.defineProperty(document, 'hidden', { configurable: true, get: () => hidden });
      });

      // The property defined on the document itself goes, and the one of every document is back
      afterEach(() => delete (document as { hidden?: boolean }).hidden);

      it('reads nothing, and goes on when the tab is back in view', async () => {
        await show(pageOf([entry()]));

        setHidden(true);
        await waitForNextRead();
        backend.expectNone((r) => r.url === '/api/audit-log');

        setHidden(false);
        await waitForNextRead();
        backend.expectOne((r) => r.url === '/api/audit-log').flush(pageOf([entry()]));
      });

      it('reads nothing by itself when the page is opened in a hidden tab', async () => {
        hidden = true;
        await show(pageOf([entry()]));

        await waitForNextRead();

        backend.expectNone((r) => r.url === '/api/audit-log');
        expect(rows().length).toBe(1);
      });
    });
  });

  it('leaves it to the paginator to tell a screen reader how many transfers there are', async () => {
    await show(pageOf([entry()], 0, 41));

    expect(range()?.getAttribute('aria-live')).toBe('polite');
    expect(range()?.textContent?.trim()).toBe('1 – 20 of 41');
    // No live region of the page's own: a second one would have every new transfer read out twice
    const own = Array.from(page().querySelectorAll('[aria-live]')).filter(
      (each) => !each.closest('mat-paginator'),
    );
    expect(own).toEqual([]);
  });

  describe('on a phone', () => {
    beforeEach(() => {
      TestBed.overrideProvider(BreakpointObserver, {
        useValue: { observe: () => of({ matches: true, breakpoints: {} }) },
      });
    });

    function lines(): HTMLElement[] {
      return Array.from(page().querySelectorAll<HTMLElement>('li.entry'));
    }

    it('shows each transfer as a row with its amount, and no table', async () => {
      await show(
        pageOf([entry(), entry({ id: 8, transferId: 3, amount: 1250.5, currency: 'USD' })]),
      );

      expect(page().querySelector('table')).toBeNull();
      expect(lines().map((row) => row.querySelector('.amount')?.textContent?.trim())).toEqual([
        '€25.00',
        '$1,250.50',
      ]);
    });

    it('names the transfer and its date, then both accounts', async () => {
      await show(pageOf([entry()]));

      const [row] = lines();
      expect(row.querySelector('.when')?.textContent?.replace(/\s+/g, ' ').trim()).toContain(
        '#4 · Dec 7, 2026',
      );
      expect(row.textContent).toContain('From ES80 9999 0001 4500 0000 0001');
      expect(row.textContent).toContain('To ES88 9999 0001 4400 0000 0003');
    });

    it('keeps the paginator under the rows', async () => {
      await show(pageOf([entry()], 0, 41));

      expect(range()?.textContent?.trim()).toBe('1 – 20 of 41');
    });
  });
});
