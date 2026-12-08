import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MatButtonHarness } from '@angular/material/button/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatDialogHarness } from '@angular/material/dialog/testing';
import { MatSnackBarHarness } from '@angular/material/snack-bar/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { CardDetail } from './card-detail';
import { CardResponse, DailyLimitResponse } from './models';

const IBAN = 'ES8099990001450000000001';

function card(overrides: Partial<CardResponse> = {}): CardResponse {
  return {
    id: 5,
    maskedNumber: '**** **** **** 5678',
    expiry: '12/30',
    type: 'DEBIT',
    status: 'ACTIVE',
    dailyLimit: 600,
    accountIban: IBAN,
    ...overrides,
  };
}

function limit(overrides: Partial<DailyLimitResponse> = {}): DailyLimitResponse {
  return {
    cardId: 5,
    dailyLimit: 600,
    paidToday: 25.5,
    left: 574.5,
    currency: 'EUR',
    day: '2026-12-08',
    ...overrides,
  };
}

const NOT_FOUND = { status: 404, statusText: 'Not Found' };
const PROBLEM = { title: 'Not Found', status: 404, detail: 'Card 5 does not exist' };

describe('CardDetail', () => {
  let harness: RouterTestingHarness;
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: 'cards/:id', component: CardDetail }]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    });
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  function page(): HTMLElement {
    return harness.fixture.nativeElement;
  }

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    TestBed.tick();
  }

  async function open(url = '/cards/5'): Promise<void> {
    harness = await RouterTestingHarness.create(url);
    await settle();
  }

  async function answer(body: CardResponse, left: DailyLimitResponse = limit()): Promise<void> {
    backend.expectOne('/api/cards/5').flush(body);
    backend.expectOne('/api/cards/5/daily-limit').flush(left);
    await settle();
    await harness.fixture.whenStable();
  }

  async function show(body: CardResponse = card()): Promise<void> {
    await open();
    await answer(body);
  }

  async function button(text: string | RegExp) {
    return TestbedHarnessEnvironment.loader(harness.fixture).getHarness(
      MatButtonHarness.with({ text }),
    );
  }

  it('shows a progress bar while the card loads', async () => {
    await open();

    expect(page().querySelector('mat-progress-bar')).not.toBeNull();
    backend.expectOne('/api/cards/5');
    backend.expectOne('/api/cards/5/daily-limit');
  });

  it('shows the card, its account, expiry, limit and what is left today', async () => {
    await show();

    expect(page().querySelector('iv-card-tile')?.textContent).toContain('•••• •••• •••• 5678');
    const text = page().textContent!;
    expect(text).toContain('Debit card');
    expect(text).toContain('Active');
    expect(text).toContain('12/30');
    expect(text).toContain('€600.00');
    expect(text).toContain('€25.50');
    expect(text).toContain('€574.50');
    expect(page().querySelector('mat-progress-bar')).toBeNull();
  });

  it('links the account IBAN, in groups of four, to the account page', async () => {
    await show();

    const link = page().querySelector<HTMLAnchorElement>('a[href="/accounts/' + IBAN + '"]');
    expect(link?.textContent?.trim()).toBe('ES80 9999 0001 4500 0000 0001');
  });

  it('shows the problem of the API when the card does not exist, and tries again', async () => {
    await open();
    backend.expectOne('/api/cards/5').flush(PROBLEM, NOT_FOUND);
    backend.expectOne('/api/cards/5/daily-limit').flush(PROBLEM, NOT_FOUND);
    await settle();
    await harness.fixture.whenStable();

    expect(page().querySelector('[role="alert"]')?.textContent).toContain('Card 5 does not exist');
    expect(page().querySelector('iv-card-tile')).toBeNull();

    page().querySelector<HTMLButtonElement>('[role="alert"] button')!.click();
    await settle();
    backend.expectOne('/api/cards/5').flush(card());
    backend.expectOne('/api/cards/5/daily-limit').flush(limit());
    await settle();
    await harness.fixture.whenStable();
    expect(page().querySelector('iv-card-tile')).not.toBeNull();
  });

  it('asks nothing and says so when the address has no card number', async () => {
    await open('/cards/abc');

    backend.expectNone(() => true);
    expect(page().querySelector('[role="alert"]')?.textContent).toContain('no card');
  });

  describe('changing the status of the card', () => {
    it('blocks an active card with a PUT, then reads it again and says so', async () => {
      await show();

      await (await button('Block')).click();
      const request = backend.expectOne('/api/cards/5/status');
      expect(request.request.method).toBe('PUT');
      expect(request.request.body).toEqual({ status: 'BLOCKED' });
      request.flush(card({ status: 'BLOCKED' }));
      await settle();
      backend.expectOne('/api/cards/5').flush(card({ status: 'BLOCKED' }));
      backend.expectOne('/api/cards/5/daily-limit').flush(limit());
      await settle();
      await harness.fixture.whenStable();

      expect(page().querySelector('iv-card-tile')?.textContent).toContain('Blocked');
      expect(await button('Unblock')).toBeTruthy();
      const snackBar = await TestbedHarnessEnvironment.documentRootLoader(harness.fixture).getHarness(
        MatSnackBarHarness,
      );
      expect(await snackBar.getMessage()).toContain('5678');
    });

    it('asks before cancelling, and sends nothing when the user keeps the card', async () => {
      await show();

      await (await button('Cancel card')).click();
      const dialog = await TestbedHarnessEnvironment.documentRootLoader(harness.fixture).getHarness(
        MatDialogHarness,
      );
      expect(await dialog.getText()).toContain('final');
      await (await dialog.getHarness(MatButtonHarness.with({ text: 'Keep card' }))).click();

      backend.expectNone('/api/cards/5/status');
    });

    it('cancels the card once the user confirms', async () => {
      await show();

      await (await button('Cancel card')).click();
      const dialog = await TestbedHarnessEnvironment.documentRootLoader(harness.fixture).getHarness(
        MatDialogHarness,
      );
      await (await dialog.getHarness(MatButtonHarness.with({ text: 'Cancel card' }))).click();

      const request = backend.expectOne('/api/cards/5/status');
      expect(request.request.body).toEqual({ status: 'CANCELLED' });
      request.flush(card({ status: 'CANCELLED' }));
      await settle();
      backend.expectOne('/api/cards/5').flush(card({ status: 'CANCELLED' }));
      backend.expectOne('/api/cards/5/daily-limit').flush(limit());
      await settle();
      await harness.fixture.whenStable();

      expect(page().textContent).toContain('Cancelled');
    });

    it('offers nothing on a cancelled card, which is final', async () => {
      await show(card({ status: 'CANCELLED' }));

      expect(page().querySelectorAll('.actions button').length).toBe(0);
    });

    it('shows the reason when the API refuses', async () => {
      await show();

      await (await button('Block')).click();
      backend
        .expectOne('/api/cards/5/status')
        .flush({ title: 'Conflict', status: 409, detail: 'Card is cancelled' }, { status: 409, statusText: 'Conflict' });
      await settle();
      backend.expectOne('/api/cards/5').flush(card());
      backend.expectOne('/api/cards/5/daily-limit').flush(limit());
      await settle();
      await harness.fixture.whenStable();

      expect(page().querySelector('[role="alert"]')?.textContent).toContain('Card is cancelled');
    });
  });
});
