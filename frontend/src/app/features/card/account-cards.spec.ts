import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatButtonHarness } from '@angular/material/button/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatDialogHarness } from '@angular/material/dialog/testing';
import { MatSnackBarHarness } from '@angular/material/snack-bar/testing';
import { provideRouter } from '@angular/router';
import { logInAs } from '../../../testing/log-in';
import { AccountResponse } from '../account/models';
import { AccountCards } from './account-cards';
import { CardResponse } from './models';

const IBAN = 'ES8099990001450000000001';
const URL = `/api/accounts/${IBAN}/cards`;

function account(overrides: Partial<AccountResponse> = {}): AccountResponse {
  return {
    iban: IBAN,
    type: 'CHECKING',
    currency: 'EUR',
    balance: 100,
    status: 'ACTIVE',
    createdAt: '2026-12-01T10:00:00Z',
    ...overrides,
  };
}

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

const CONFLICT = { status: 409, statusText: 'Conflict' };

describe('AccountCards', () => {
  let fixture: ComponentFixture<AccountCards>;
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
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

  // Shows the cards of an account and answers the request that reads them
  async function show(
    cards: CardResponse[] | { body: object; status: number; statusText: string },
    current = account(),
  ): Promise<void> {
    fixture = TestBed.createComponent(AccountCards);
    fixture.componentRef.setInput('account', current);
    await settle();
    const request = backend.expectOne(URL);
    if (Array.isArray(cards)) {
      request.flush(cards);
    } else {
      request.flush(cards.body, { status: cards.status, statusText: cards.statusText });
    }
    await fixture.whenStable();
  }

  async function button(text: string | RegExp) {
    return TestbedHarnessEnvironment.loader(fixture).getHarness(MatButtonHarness.with({ text }));
  }

  function tiles(): HTMLElement[] {
    return Array.from(page().querySelectorAll<HTMLElement>('iv-card-tile'));
  }

  // The list is read again after a change: answers that request with the given cards
  async function answerReload(cards: CardResponse[]): Promise<void> {
    await settle();
    backend.expectOne(URL).flush(cards);
    await fixture.whenStable();
  }

  it('shows a progress bar while the cards load', async () => {
    fixture = TestBed.createComponent(AccountCards);
    fixture.componentRef.setInput('account', account());
    await settle();

    expect(page().querySelector('mat-progress-bar')).not.toBeNull();
    backend.expectOne(URL);
  });

  it('shows each card of the account as a tile', async () => {
    await show([card(), card({ id: 6, maskedNumber: '**** **** **** 1111' })]);

    expect(tiles().length).toBe(2);
    expect(tiles()[0].textContent).toContain('•••• •••• •••• 5678');
    expect(tiles()[1].textContent).toContain('•••• •••• •••• 1111');
    expect(page().querySelector('mat-progress-bar')).toBeNull();
  });

  it('does not read the cards again when the page reads the same account again', async () => {
    await show([card()]);

    fixture.componentRef.setInput('account', account({ balance: 85 }));
    await settle();

    backend.expectNone(URL);
    expect(tiles().length).toBe(1);
    expect(page().querySelector('mat-progress-bar')).toBeNull();
  });

  it('says there are no cards yet and offers to issue one', async () => {
    await show([]);

    expect(page().querySelector('.empty')?.textContent).toContain('No cards yet');
    expect(tiles()).toEqual([]);
    expect(await button(/Issue a card/)).toBeTruthy();
  });

  it('shows the problem the API answers when the cards cannot be read, and tries again', async () => {
    await show({
      body: { title: 'Forbidden', status: 403, detail: 'You may not access this resource' },
      status: 403,
      statusText: 'Forbidden',
    });

    expect(page().querySelector('[role="alert"]')?.textContent).toContain(
      'You may not access this resource',
    );
    page().querySelector<HTMLButtonElement>('[role="alert"] button')!.click();
    await answerReload([card()]);
    expect(tiles().length).toBe(1);
  });

  describe('issuing a card', () => {
    it('is offered on an active account only', async () => {
      await show([], account({ status: 'FROZEN' }));

      expect(page().textContent).not.toContain('Issue a card');
      expect(page().querySelector('.empty')?.textContent).toContain('No cards yet');
    });

    it('posts to the account, then reads the cards again and says so', async () => {
      await show([]);

      await (await button(/Issue a card/)).click();
      const request = backend.expectOne(URL);
      expect(request.request.method).toBe('POST');
      request.flush(card(), { status: 201, statusText: 'Created' });
      await answerReload([card()]);

      expect(tiles().length).toBe(1);
      const snackBar = await TestbedHarnessEnvironment.documentRootLoader(fixture).getHarness(
        MatSnackBarHarness,
      );
      expect(await snackBar.getMessage()).toContain('5678');
    });

    it('disables the button while the request runs', async () => {
      await show([]);

      await (await button(/Issue a card/)).click();

      expect(await (await button(/Issue a card/)).isDisabled()).toBe(true);
      backend.expectOne(URL).flush(card(), { status: 201, statusText: 'Created' });
    });

    it('shows the reason when the API refuses', async () => {
      await show([]);

      await (await button(/Issue a card/)).click();
      backend
        .expectOne(URL)
        .flush(
          { title: 'Conflict', status: 409, detail: 'Account is not active' },
          CONFLICT,
        );
      await settle();
      await fixture.whenStable();

      expect(page().querySelector('[role="alert"]')?.textContent).toContain('Account is not active');
      expect(await (await button(/Issue a card/)).isDisabled()).toBe(false);
    });
  });

  describe('changing the status of a card', () => {
    it('offers Block and Cancel on an active card', async () => {
      await show([card()]);

      expect(await button('Block')).toBeTruthy();
      expect(await button('Cancel card')).toBeTruthy();
      expect(page().textContent).not.toContain('Unblock');
    });

    it('offers Unblock and Cancel on a blocked card', async () => {
      await show([card({ status: 'BLOCKED' })]);

      expect(await button('Unblock')).toBeTruthy();
      expect(await button('Cancel card')).toBeTruthy();
      expect(page().textContent).not.toMatch(/\bBlock\b(?!ed)/);
    });

    it('names each button after its card, for a screen reader', async () => {
      await show([card(), card({ id: 6, maskedNumber: '**** **** **** 9999', status: 'BLOCKED' })]);

      const names = Array.from(page().querySelectorAll('.actions button')).map((each) =>
        each.getAttribute('aria-label'),
      );
      expect(names).toEqual([
        'Block card ending 5678',
        'Cancel card ending 5678',
        'Unblock card ending 9999',
        'Cancel card ending 9999',
      ]);
    });

    it('links each tile to its card page, with the buttons outside the link', async () => {
      await show([card(), card({ id: 6, maskedNumber: '**** **** **** 1111' })]);

      const links = Array.from(page().querySelectorAll<HTMLAnchorElement>('a.tile-link'));
      expect(links.map((link) => link.getAttribute('href'))).toEqual(['/cards/5', '/cards/6']);
      expect(links[1].getAttribute('aria-label')).toBe('Open card ending 1111');
      expect(links[0].querySelector('iv-card-tile')).not.toBeNull();
      expect(page().querySelectorAll('a.tile-link button').length).toBe(0);
      expect(page().querySelectorAll('.actions button').length).toBe(4);
    });

    // The card pages are the customers' own: the administrator would be sent back to the home page
    it('shows the administrator the tiles without a link, and keeps the buttons', async () => {
      await logInAs(['ADMIN']);
      await show([card()]);

      expect(page().querySelector('a.tile-link')).toBeNull();
      expect(tiles().length).toBe(1);
      expect(page().querySelectorAll('.actions button').length).toBe(2);
    });

    it('offers nothing on a cancelled card, which is final', async () => {
      await show([card({ status: 'CANCELLED' })]);

      expect(page().querySelectorAll('.actions button').length).toBe(0);
      expect(page().querySelector('iv-card-tile')?.textContent).toContain('Cancelled');
    });

    it.each([
      ['ACTIVE', 'Block', 'BLOCKED'],
      ['BLOCKED', 'Unblock', 'ACTIVE'],
    ] as const)('puts a %s card to its new status with %s', async (from, label, to) => {
      await show([card({ status: from })]);

      await (await button(label)).click();
      const request = backend.expectOne('/api/cards/5/status');
      expect(request.request.method).toBe('PUT');
      expect(request.request.body).toEqual({ status: to });
      request.flush(card({ status: to }));
      await answerReload([card({ status: to })]);

      expect(tiles()[0].textContent).toContain(to === 'ACTIVE' ? 'Active' : 'Blocked');
    });

    it('disables the buttons of the card while its request runs', async () => {
      await show([card()]);

      await (await button('Block')).click();

      expect(await (await button('Block')).isDisabled()).toBe(true);
      expect(await (await button('Cancel card')).isDisabled()).toBe(true);
      backend.expectOne('/api/cards/5/status').flush(card({ status: 'BLOCKED' }));
      await answerReload([card({ status: 'BLOCKED' })]);
    });

    it('disables the buttons of every card while one request runs', async () => {
      await show([card(), card({ id: 6, maskedNumber: '**** **** **** 9999' })]);

      await (await button('Block')).click();

      const buttons = Array.from(page().querySelectorAll<HTMLButtonElement>('.actions button'));
      expect(buttons.length).toBe(4);
      expect(buttons.every((each) => each.disabled)).toBe(true);
      backend.expectOne('/api/cards/5/status').flush(card({ status: 'BLOCKED' }));
      await answerReload([card({ status: 'BLOCKED' }), card({ id: 6 })]);
    });

    it('shows the detail of a refusal and reads the cards again', async () => {
      await show([card()]);

      await (await button('Block')).click();
      backend
        .expectOne('/api/cards/5/status')
        .flush({ title: 'Conflict', status: 409, detail: 'The card is cancelled' }, CONFLICT);
      await answerReload([card({ status: 'CANCELLED' })]);

      expect(page().querySelector('[role="alert"]')?.textContent).toContain('The card is cancelled');
      expect(page().querySelectorAll('.actions button').length).toBe(0);
    });
  });

  describe('cancelling a card', () => {
    async function pressCancel(): Promise<MatDialogHarness> {
      await (await button('Cancel card')).click();
      return TestbedHarnessEnvironment.documentRootLoader(fixture).getHarness(MatDialogHarness);
    }

    it('asks first and says it is final and cannot be undone', async () => {
      await show([card()]);

      const dialog = await pressCancel();

      const text = await (await dialog.host()).text();
      expect(text).toContain('5678');
      expect(text).toContain('final');
      expect(text).toContain('cannot be undone');
      backend.expectNone('/api/cards/5/status');
    });

    it('names the way out Keep card, so it is not confused with Cancel card', async () => {
      await show([card()]);
      const dialog = await pressCancel();

      const labels = await Promise.all(
        (await dialog.getAllHarnesses(MatButtonHarness)).map((each) => each.getText()),
      );
      expect(labels).toEqual(['Keep card', 'Cancel card']);
    });

    it('opens one dialog however many times the button is pressed', async () => {
      await show([card()]);
      const cancel = page().querySelector<HTMLButtonElement>('button[aria-label^="Cancel card"]')!;

      cancel.click();
      cancel.click();
      await settle();

      const dialogs = await TestbedHarnessEnvironment.documentRootLoader(fixture).getAllHarnesses(
        MatDialogHarness,
      );
      expect(dialogs.length).toBe(1);
    });

    it('asks again once the dialog is closed', async () => {
      await show([card()]);
      const first = await pressCancel();
      await (await first.getHarness(MatButtonHarness.with({ text: 'Keep card' }))).click();

      const second = await pressCancel();

      expect(await (await second.host()).text()).toContain('final');
    });

    it('sends nothing when the customer keeps the card', async () => {
      await show([card()]);
      const dialog = await pressCancel();

      await (await dialog.getHarness(MatButtonHarness.with({ text: 'Keep card' }))).click();

      backend.expectNone('/api/cards/5/status');
      expect(tiles().length).toBe(1);
    });

    it('puts the card to CANCELLED once the customer confirms', async () => {
      await show([card()]);
      const dialog = await pressCancel();

      await (await dialog.getHarness(MatButtonHarness.with({ text: 'Cancel card' }))).click();
      const request = backend.expectOne('/api/cards/5/status');
      expect(request.request.body).toEqual({ status: 'CANCELLED' });
      request.flush(card({ status: 'CANCELLED' }));
      await answerReload([card({ status: 'CANCELLED' })]);

      expect(page().querySelectorAll('.actions button').length).toBe(0);
    });
  });
});
