import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatPaginatorHarness } from '@angular/material/paginator/testing';
import { Paged } from '../../shared/paged';
import { AuditLog } from './audit-log';
import { AuditEntryResponse } from './models';

const ANA = 'ES8099990001450000000001';
const BRUNO = 'ES8899990001440000000003';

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
      ],
    });
    backend = TestBed.inject(HttpTestingController);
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
  async function answer(pageNumber: number, body: object, init?: { status: number; statusText: string }) {
    await settle();
    const request = backend.expectOne((r) => r.url === '/api/audit-log');
    expect(request.request.params.get('page')).toBe(String(pageNumber));
    expect(request.request.params.get('size')).toBe('20');
    request.flush(body, init);
    await fixture.whenStable();
  }

  async function show(body: object, init?: { status: number; statusText: string }): Promise<void> {
    fixture = TestBed.createComponent(AuditLog);
    await answer(0, body, init);
  }

  it('shows a progress bar while the log loads', async () => {
    fixture = TestBed.createComponent(AuditLog);
    await settle();

    expect(page().querySelector('mat-progress-bar')).not.toBeNull();
    backend.expectOne((r) => r.url === '/api/audit-log');
  });

  it('shows each transfer: when it was recorded, its number, both accounts and the amount', async () => {
    await show(
      pageOf([entry(), entry({ id: 8, transferId: 3, amount: 1250.5, currency: 'USD' })]),
    );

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
    const paginator = await TestbedHarnessEnvironment.loader(fixture).getHarness(MatPaginatorHarness);
    expect(await paginator.getRangeLabel()).toBe('1 – 20 of 41');

    // Pressed in the DOM: the harness would wait for the request this press starts
    page().querySelector<HTMLButtonElement>('.mat-mdc-paginator-navigation-next')!.click();
    await settle();

    expect(rows().length).toBe(1);
    expect(page().querySelector('mat-progress-bar')).not.toBeNull();
    await answer(1, pageOf([entry({ id: 2, transferId: 1 })], 1, 41));
    expect(rows()[0]).toContain('#1');
    expect(await paginator.getRangeLabel()).toBe('21 – 40 of 41');
  });

  it('leaves it to the paginator to tell a screen reader how many transfers there are', async () => {
    await show(pageOf([entry()], 0, 41));

    const range = page().querySelector('.mat-mdc-paginator-range-label');
    expect(range?.getAttribute('aria-live')).toBe('polite');
    expect(range?.textContent?.trim()).toBe('1 – 20 of 41');
    // No live region of the page's own: a second one would have every new transfer read out twice
    const own = Array.from(page().querySelectorAll('[aria-live]')).filter(
      (each) => !each.closest('mat-paginator'),
    );
    expect(own).toEqual([]);
  });
});
