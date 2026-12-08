import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  provideHttpClientTesting,
  TestRequest,
} from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { logInAs } from '../../../testing/log-in';
import { TransactionFeed, TransactionResponse } from './models';
import { RecentActivity } from './recent-activity';

const IBAN = 'ES8099990001450000000001';
const OTHER = 'ES2799990001450000000003';

function movement(id: number): TransactionResponse {
  return {
    id,
    type: 'DEPOSIT',
    amount: 10,
    balanceAfter: 10 * id,
    currency: 'EUR',
    counterpartyIban: null,
    description: `Movement ${id}`,
    createdAt: '2026-12-05T10:00:00Z',
  };
}

describe('RecentActivity', () => {
  let fixture: ComponentFixture<RecentActivity>;
  let backend: HttpTestingController;

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    backend = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(RecentActivity);
    fixture.componentRef.setInput('iban', IBAN);
    await settle();
  });

  afterEach(() => backend.verify());

  // The feed is a resource: a tick sends its request, and a macrotask lets the answer reach the page
  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    TestBed.tick();
  }

  function feedRequest(iban = IBAN): TestRequest {
    return backend.expectOne((r) => r.url === `/api/accounts/${iban}/transactions/feed`);
  }

  async function answer(request: TestRequest, feed: TransactionFeed): Promise<void> {
    request.flush(feed);
    await fixture.whenStable();
  }

  function page(): HTMLElement {
    return fixture.nativeElement;
  }

  function descriptions(): string[] {
    return Array.from(page().querySelectorAll('tr.movement .text')).map(
      (cell) => cell.textContent?.trim() ?? '',
    );
  }

  function loadMore(): HTMLButtonElement | undefined {
    return Array.from(page().querySelectorAll('button')).find((button) =>
      button.textContent?.includes('Load more'),
    );
  }

  it('reads the ten newest movements of the account', async () => {
    const request = feedRequest();

    expect(request.request.params.get('limit')).toBe('10');
    expect(request.request.params.has('cursor')).toBe(false);
    await answer(request, { data: [movement(3), movement(2)], nextCursor: null });
    expect(descriptions()).toEqual(['Movement 3', 'Movement 2']);
  });

  it('adds the older movements under the ones shown, then stops when there are no more', async () => {
    await answer(feedRequest(), { data: [movement(5), movement(4)], nextCursor: 4 });

    loadMore()!.click();
    await settle();
    const older = feedRequest();
    expect(older.request.params.get('cursor')).toBe('4');
    await answer(older, { data: [movement(3)], nextCursor: null });

    expect(descriptions()).toEqual(['Movement 5', 'Movement 4', 'Movement 3']);
    expect(loadMore()).toBeUndefined();
  });

  it('keeps the same Load more button on screen, disabled, while the older movements load', async () => {
    await answer(feedRequest(), { data: [movement(5), movement(4)], nextCursor: 4 });
    const button = loadMore()!;

    button.click();
    await settle();

    expect(loadMore()).toBe(button);
    expect(button.getAttribute('aria-disabled')).toBe('true');
    await answer(feedRequest(), { data: [movement(3)], nextCursor: 3 });
    expect(loadMore()).toBe(button);
    expect(button.getAttribute('aria-disabled')).not.toBe('true');
  });

  it('offers no Load more while the newest movements are read again', async () => {
    await answer(feedRequest(), { data: [movement(5), movement(4)], nextCursor: 4 });

    fixture.componentInstance.refresh();
    await settle();

    expect(loadMore()).toBeUndefined();
    await answer(feedRequest(), { data: [movement(6), movement(5)], nextCursor: 5 });
    expect(descriptions()).toEqual(['Movement 6', 'Movement 5']);
    expect(loadMore()).toBeDefined();
  });

  // The customer read down to movement 4; a new movement 6 arrives
  async function readTwoPages(): Promise<void> {
    await answer(feedRequest(), { data: [movement(5)], nextCursor: 5 });
    loadMore()!.click();
    await settle();
    await answer(feedRequest(), { data: [movement(4)], nextCursor: 3 });
  }

  it('adds only the new movements on top and keeps the older pages already read', async () => {
    await readTwoPages();

    fixture.componentInstance.refresh();
    await settle();

    expect(descriptions()).toEqual(['Movement 5', 'Movement 4']);
    const newest = feedRequest();
    expect(newest.request.params.has('cursor')).toBe(false);
    await answer(newest, { data: [movement(6), movement(5)], nextCursor: 5 });
    await settle();
    expect(descriptions()).toEqual(['Movement 6', 'Movement 5', 'Movement 4']);
  });

  it('goes on loading from where the customer had read to after a refresh', async () => {
    await readTwoPages();
    fixture.componentInstance.refresh();
    await settle();
    await answer(feedRequest(), { data: [movement(6), movement(5)], nextCursor: 5 });

    loadMore()!.click();
    await settle();
    const older = feedRequest();
    expect(older.request.params.get('cursor')).toBe('3');
    await answer(older, { data: [movement(3)], nextCursor: null });
    expect(descriptions()).toEqual(['Movement 6', 'Movement 5', 'Movement 4', 'Movement 3']);
  });

  it('keeps the rows when the refresh cannot be read', async () => {
    await readTwoPages();

    fixture.componentInstance.refresh();
    await settle();
    feedRequest().flush(null, { status: 500, statusText: 'Server Error' });
    await fixture.whenStable();

    expect(descriptions()).toEqual(['Movement 5', 'Movement 4']);
  });

  // More new movements than a page holds: the rows read so far would leave a hole, so it starts again
  it('starts again from the newest page when the new movements leave a gap', async () => {
    await readTwoPages();

    fixture.componentInstance.refresh();
    await settle();
    await answer(feedRequest(), { data: [movement(9), movement(8)], nextCursor: 8 });
    await settle();

    await answer(feedRequest(), { data: [movement(9), movement(8)], nextCursor: 8 });
    expect(descriptions()).toEqual(['Movement 9', 'Movement 8']);
    expect(loadMore()).toBeDefined();
  });

  it('says so when the account has no movements yet', async () => {
    await answer(feedRequest(), { data: [], nextCursor: null });

    expect(page().querySelector('.none')?.textContent).toContain('No movements yet');
    expect(page().querySelector('table')).toBeNull();
  });

  it('shows the problem with a way to try again', async () => {
    feedRequest().flush(
      { title: 'Internal Server Error', status: 500, detail: 'Something went wrong' },
      { status: 500, statusText: 'Internal Server Error' },
    );
    await fixture.whenStable();

    expect(page().querySelector('[role="alert"]')).not.toBeNull();
    const retry = Array.from(page().querySelectorAll('button')).find((button) =>
      button.textContent?.includes('Try again'),
    )!;
    retry.click();
    await settle();
    await answer(feedRequest(), { data: [movement(1)], nextCursor: null });
    expect(descriptions()).toEqual(['Movement 1']);
  });

  it('starts again from the newest movements of another account', async () => {
    await answer(feedRequest(), { data: [movement(5)], nextCursor: 5 });
    loadMore()!.click();
    await settle();
    await answer(feedRequest(), { data: [movement(4)], nextCursor: 4 });

    fixture.componentRef.setInput('iban', OTHER);
    await settle();
    const request = feedRequest(OTHER);

    expect(request.request.params.has('cursor')).toBe(false);
    await answer(request, { data: [movement(9)], nextCursor: null });
    expect(descriptions()).toEqual(['Movement 9']);
  });

  it('links to the whole history of the account', async () => {
    await answer(feedRequest(), { data: [movement(1)], nextCursor: null });

    const link = page().querySelector<HTMLAnchorElement>('a.all');
    expect(link?.getAttribute('href')).toBe(`/transactions?iban=${IBAN}`);
  });

  // The whole history is a page of the customer's own accounts, which the administrator cannot open
  it('offers the administrator the movements, and no link to the whole history', async () => {
    await logInAs(['ADMIN']);
    await answer(feedRequest(), { data: [movement(1)], nextCursor: null });

    expect(page().querySelector('a.all')).toBeNull();
    expect(descriptions()).toEqual(['Movement 1']);
  });
});
