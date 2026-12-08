import { Component, inject, input, linkedSignal } from '@angular/core';
import { MatButton } from '@angular/material/button';
import { MatProgressBar } from '@angular/material/progress-bar';
import { RouterLink } from '@angular/router';
import { Session } from '../../core/auth/session';
import { LoadError } from '../../shared/load-error';
import { TransactionFeed, TransactionResponse } from './models';
import { MovementTable } from './movement-table';
import { TransactionApi } from './transaction-api';

const FEED_LIMIT = 10;

// The newest movements of one account, read with the cursor feed of the API: "Load more" asks for the
// movements older than the last one shown and adds them underneath, until the API says there are none
@Component({
  selector: 'iv-recent-activity',
  imports: [LoadError, MatButton, MatProgressBar, MovementTable, RouterLink],
  templateUrl: './recent-activity.html',
  styleUrl: './recent-activity.scss',
})
export class RecentActivity {
  readonly iban = input.required<string>();

  // The whole history is a page of the customer's own accounts: the administrator gets no link to it
  protected readonly isAdmin = inject(Session).isAdmin;

  // The cursor of the page being read: none for the newest page, and none again for another account
  private readonly cursor = linkedSignal<string, number | undefined>({
    source: this.iban,
    computation: () => undefined,
  });
  private readonly api = inject(TransactionApi);
  protected readonly page = this.api.feed(() => ({
    iban: this.iban(),
    limit: FEED_LIMIT,
    cursor: this.cursor(),
  }));

  // Every movement read so far. The newest page starts the list again; each older page is added under
  // it. While a page loads the rows on screen stay, unless they belong to another account
  protected readonly movements = linkedSignal<
    { iban: string; cursor: number | undefined; page: TransactionFeed | undefined },
    readonly TransactionResponse[]
  >({
    source: () => ({
      iban: this.iban(),
      cursor: this.cursor(),
      page: this.page.hasValue() ? this.page.value() : undefined,
    }),
    computation: ({ iban, cursor, page }, previous) => {
      const shown = previous?.source.iban === iban ? previous.value : [];
      if (page === undefined) {
        return shown;
      }
      return cursor === undefined ? page.data : [...shown, ...page.data];
    },
  });

  // The cursor "Load more" offers. It stays while an older page loads, so the button is not removed
  // and the focus stays on it; while the newest page is read again it is none, since the old one is stale
  protected readonly nextCursor = linkedSignal<
    { iban: string; cursor: number | undefined; next: number | null | undefined },
    number | null
  >({
    source: () => ({
      iban: this.iban(),
      cursor: this.cursor(),
      next: this.page.hasValue() && !this.page.isLoading() ? this.page.value().nextCursor : undefined,
    }),
    computation: ({ iban, cursor, next }, previous) => {
      if (next !== undefined) {
        return next;
      }
      return cursor !== undefined && previous?.source.iban === iban ? previous.value : null;
    },
  });

  // After a movement on the account. With only the newest page shown it is read again. With older pages
  // loaded the newest page is read apart and only its new rows go on top, so what the customer has
  // scrolled to stays; "Load more" goes on from the oldest page read
  refresh(): void {
    if (this.cursor() === undefined) {
      this.page.reload();
    } else {
      void this.addNewest();
    }
  }

  private async addNewest(): Promise<void> {
    const iban = this.iban();
    let newest: TransactionFeed;
    try {
      newest = await this.api.latest(iban, FEED_LIMIT);
    } catch {
      return; // the rows on screen stay; the next movement tries again
    }
    if (this.iban() !== iban) {
      return;
    }
    const first = this.movements()[0]?.id ?? 0;
    const added = newest.data.filter((movement) => movement.id > first);
    // A whole page of new rows may leave a hole under it: then it starts again from the newest page
    if (newest.nextCursor !== null && added.length === newest.data.length) {
      this.cursor.set(undefined);
      return;
    }
    this.movements.update((shown) => [...added, ...shown]);
  }

  protected loadMore(nextCursor: number): void {
    if (!this.page.isLoading()) {
      this.cursor.set(nextCursor);
    }
  }
}
