import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { logInAs } from '../../../testing/log-in';
import { Paged } from '../../shared/paged';
import accountRoutes from './account.routes';
import { AccountResponse, CustomerSummary } from './models';

function pageOf(content: CustomerSummary[], number = 0, totalElements = content.length) {
  return {
    content,
    page: { size: 10, number, totalElements, totalPages: Math.ceil(totalElements / 10) },
  } satisfies Paged<CustomerSummary>;
}

const ANA: CustomerSummary = { id: 1, firstName: 'Ana', closedAt: null };
const LUIS: CustomerSummary = { id: 2, firstName: 'Luis', closedAt: '2026-12-03T09:00:00Z' };

const ACCOUNT: AccountResponse = {
  iban: 'ES8099990001450000000001',
  type: 'CHECKING',
  currency: 'EUR',
  balance: 75,
  status: 'ACTIVE',
  createdAt: '2026-12-01T10:00:00Z',
};

describe('CustomerDirectory', () => {
  let harness: RouterTestingHarness;
  let backend: HttpTestingController;

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: 'accounts', children: accountRoutes }]),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
    backend = TestBed.inject(HttpTestingController);
    await logInAs(['ADMIN']);
    harness = await RouterTestingHarness.create('/accounts');
  });

  afterEach(() => backend.verify());

  function page(): HTMLElement {
    return harness.fixture.nativeElement;
  }

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    TestBed.tick();
  }

  async function answerCustomers(pageNumber: number, size: number, body: object): Promise<void> {
    await settle();
    const request = backend.expectOne((r) => r.url === '/api/customers');
    expect(request.request.params.get('page')).toBe(String(pageNumber));
    expect(request.request.params.get('size')).toBe(String(size));
    request.flush(body);
    await harness.fixture.whenStable();
  }

  it('shows the administrator the customers instead of accounts of their own', async () => {
    await answerCustomers(0, 10, pageOf([ANA, LUIS]));

    const rows = Array.from(page().querySelectorAll('tr.customer'));
    expect(rows.map((row) => row.querySelector('.name')?.textContent?.trim())).toEqual([
      'Ana',
      'Luis',
    ]);
    expect(rows.map((row) => row.querySelector('.iv-status')?.textContent?.trim())).toEqual([
      'Active',
      'Closed',
    ]);
    backend.expectNone((r) => r.url.endsWith('/accounts'));
  });

  it('asks the API for the next page', async () => {
    await answerCustomers(0, 10, pageOf([ANA], 0, 25));

    // A click through the harness would wait for the page that is still loading, so it is a plain one
    const next = page().querySelector<HTMLButtonElement>('button[aria-label="Next page"]')!;
    next.click();

    await answerCustomers(1, 10, pageOf([LUIS], 1, 25));
    expect(page().querySelector('tr.customer .name')?.textContent?.trim()).toBe('Luis');
  });

  it('keeps the current page and its paginator on screen while the next one loads', async () => {
    await answerCustomers(0, 10, pageOf([ANA], 0, 25));
    const next = page().querySelector<HTMLButtonElement>('button[aria-label="Next page"]')!;

    next.click();
    await settle();

    expect(page().querySelector('mat-paginator')).not.toBeNull();
    expect(page().querySelector('button[aria-label="Next page"]')).toBe(next);
    expect(page().querySelector('tr.customer .name')?.textContent?.trim()).toBe('Ana');
    expect(page().querySelector('mat-progress-bar')).not.toBeNull();
    await answerCustomers(1, 10, pageOf([LUIS], 1, 25));
  });

  it("shows a customer's accounts once picked, each linked to its page", async () => {
    await answerCustomers(0, 10, pageOf([ANA, LUIS]));

    page().querySelector<HTMLButtonElement>('tr.customer button')!.click();
    await settle();
    backend.expectOne('/api/customers/1/accounts').flush([ACCOUNT]);
    await harness.fixture.whenStable();

    const accounts = page().querySelector('.accounts');
    expect(accounts?.querySelector('h2')?.textContent).toContain('Ana');
    expect(accounts?.querySelector('.iban')?.textContent?.trim()).toBe(
      'ES80 9999 0001 4500 0000 0001',
    );
    expect(accounts?.querySelector('a.iban')?.getAttribute('href')).toBe(
      '/accounts/ES8099990001450000000001',
    );
  });

  it('says what the administrator does here, without calling the accounts read only', async () => {
    await answerCustomers(0, 10, pageOf([ANA, LUIS]));

    const lead = page().querySelector('.iv-lead')?.textContent ?? '';
    expect(lead).toContain('Pick a customer');
    expect(lead).toContain('open one');
    expect(lead).not.toContain('read only');
  });
});
