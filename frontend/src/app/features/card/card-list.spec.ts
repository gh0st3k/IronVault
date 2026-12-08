import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { logInAs } from '../../../testing/log-in';
import { AccountResponse } from '../account/models';
import { CardList } from './card-list';
import { CardResponse } from './models';

const MAIN = 'ES8099990001450000000001';
const SAVINGS = 'ES2799990001450000000003';

function account(iban: string, overrides: Partial<AccountResponse> = {}): AccountResponse {
  return {
    iban,
    type: 'CHECKING',
    currency: 'EUR',
    balance: 100,
    status: 'ACTIVE',
    createdAt: '2026-12-01T10:00:00Z',
    ...overrides,
  };
}

function card(id: number, iban: string, last4: string, overrides: Partial<CardResponse> = {}): CardResponse {
  return {
    id,
    maskedNumber: `**** **** **** ${last4}`,
    expiry: '12/30',
    type: 'DEBIT',
    status: 'ACTIVE',
    dailyLimit: 600,
    accountIban: iban,
    ...overrides,
  };
}

describe('CardList', () => {
  let harness: RouterTestingHarness;
  let backend: HttpTestingController;

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: 'cards', component: CardList }]),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
    backend = TestBed.inject(HttpTestingController);
    await logInAs(['CUSTOMER']);
    harness = await RouterTestingHarness.create('/cards');
  });

  afterEach(() => backend.verify());

  function page(): HTMLElement {
    return harness.fixture.nativeElement;
  }

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    TestBed.tick();
  }

  async function answerAccounts(body: object, init?: { status: number; statusText: string }) {
    await settle();
    backend.expectOne('/api/customers/42/accounts').flush(body, init);
    await settle();
  }

  async function answerCards(iban: string, cards: CardResponse[]): Promise<void> {
    backend.expectOne(`/api/accounts/${iban}/cards`).flush(cards);
    await settle();
    await harness.fixture.whenStable();
  }

  function groups(): HTMLElement[] {
    return Array.from(page().querySelectorAll<HTMLElement>('section.group'));
  }

  it('shows a progress bar while the accounts and their cards load', async () => {
    await settle();
    expect(page().querySelector('mat-progress-bar')).not.toBeNull();
    backend.expectOne('/api/customers/42/accounts');
  });

  it('groups the cards by account, each group with a link to its account', async () => {
    await answerAccounts([account(MAIN), account(SAVINGS, { type: 'SAVINGS', currency: 'USD' })]);
    backend.expectOne(`/api/accounts/${MAIN}/cards`).flush([card(1, MAIN, '1111'), card(2, MAIN, '2222')]);
    await answerCards(SAVINGS, [card(3, SAVINGS, '3333')]);

    expect(groups().length).toBe(2);
    const first = groups()[0];
    expect(first.querySelector('a')?.getAttribute('href')).toBe(`/accounts/${MAIN}`);
    expect(first.querySelector('h2')?.textContent).toContain('ES80 9999 0001 4500 0000 0001');
    expect(first.querySelectorAll('iv-card-tile').length).toBe(2);
    expect(first.textContent).toContain('•••• •••• •••• 2222');
    const second = groups()[1];
    expect(second.querySelector('a')?.getAttribute('href')).toBe(`/accounts/${SAVINGS}`);
    // The limit is in the currency of the account the group belongs to
    expect(second.querySelector('.limit')?.textContent).toContain('$600.00');
    expect(page().querySelector('mat-progress-bar')).toBeNull();
  });

  it('opens each card on its own page from a link that names the card', async () => {
    await answerAccounts([account(MAIN)]);
    await answerCards(MAIN, [card(1, MAIN, '1111'), card(2, MAIN, '2222')]);

    const links = Array.from(page().querySelectorAll<HTMLAnchorElement>('a.tile-link'));
    expect(links.map((link) => link.getAttribute('href'))).toEqual(['/cards/1', '/cards/2']);
    expect(links.map((link) => link.getAttribute('aria-label'))).toEqual([
      'Open card ending 1111',
      'Open card ending 2222',
    ]);
    expect(links[0].querySelector('iv-card-tile')).not.toBeNull();
  });

  it('leaves out the accounts that have no cards', async () => {
    await answerAccounts([account(MAIN), account(SAVINGS)]);
    backend.expectOne(`/api/accounts/${MAIN}/cards`).flush([]);
    await answerCards(SAVINGS, [card(3, SAVINGS, '3333')]);

    expect(groups().length).toBe(1);
    expect(groups()[0].querySelector('h2')?.textContent).toContain('ES27 9999 0001 4500 0000 0003');
  });

  it('says there are no cards yet and sends the customer to the accounts', async () => {
    await answerAccounts([account(MAIN)]);
    await answerCards(MAIN, []);

    expect(page().querySelector('.empty')?.textContent).toContain('No cards yet');
    expect(page().querySelector('.empty a')?.getAttribute('href')).toBe('/accounts');
    expect(groups()).toEqual([]);
  });

  it('says there are no cards yet when there are no accounts', async () => {
    await answerAccounts([]);
    await harness.fixture.whenStable();

    expect(page().querySelector('.empty')?.textContent).toContain('No cards yet');
  });

  it('shows the problem the API answers when the accounts cannot be read, and tries again', async () => {
    await answerAccounts(
      { title: 'Forbidden', status: 403, detail: 'You may not access this resource' },
      { status: 403, statusText: 'Forbidden' },
    );

    expect(page().querySelector('[role="alert"]')?.textContent).toContain(
      'You may not access this resource',
    );
    page().querySelector<HTMLButtonElement>('[role="alert"] button')!.click();
    await answerAccounts([account(MAIN)]);
    await answerCards(MAIN, [card(1, MAIN, '1111')]);
    expect(groups().length).toBe(1);
  });

  it('shows the problem when the cards of an account cannot be read, and tries again', async () => {
    await answerAccounts([account(MAIN)]);
    backend
      .expectOne(`/api/accounts/${MAIN}/cards`)
      .flush(
        { title: 'Server error', status: 500, detail: 'The cards are not available' },
        { status: 500, statusText: 'Server Error' },
      );
    await settle();
    await harness.fixture.whenStable();

    expect(page().querySelector('[role="alert"]')?.textContent).toContain(
      'The cards are not available',
    );
    page().querySelector<HTMLButtonElement>('[role="alert"] button')!.click();
    await settle();
    await answerCards(MAIN, [card(1, MAIN, '1111')]);
    expect(groups().length).toBe(1);
  });

  it('keeps the cards of the accounts that loaded when another account fails, and retries that one', async () => {
    await answerAccounts([account(MAIN), account(SAVINGS)]);
    backend
      .expectOne(`/api/accounts/${MAIN}/cards`)
      .flush(
        { title: 'Forbidden', status: 403, detail: 'You may not access this resource' },
        { status: 403, statusText: 'Forbidden' },
      );
    await answerCards(SAVINGS, [card(3, SAVINGS, '3333')]);

    expect(groups().length).toBe(2);
    expect(groups()[0].querySelector('[role="alert"]')?.textContent).toContain(
      'You may not access this resource',
    );
    expect(groups()[1].textContent).toContain('•••• •••• •••• 3333');
    expect(page().querySelector('.empty')).toBeNull();

    groups()[0].querySelector<HTMLButtonElement>('[role="alert"] button')!.click();
    await settle();
    backend.expectOne(`/api/accounts/${MAIN}/cards`).flush([card(1, MAIN, '1111')]);
    await answerCards(SAVINGS, [card(3, SAVINGS, '3333')]);
    expect(groups()[0].querySelector('[role="alert"]')).toBeNull();
    expect(groups()[0].textContent).toContain('•••• •••• •••• 1111');
  });
});
