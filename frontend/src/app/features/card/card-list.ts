import { Component, computed, inject, resource } from '@angular/core';
import { MatButton } from '@angular/material/button';
import { MatProgressBar } from '@angular/material/progress-bar';
import { RouterLink } from '@angular/router';
import { Session } from '../../core/auth/session';
import { IbanPipe } from '../../shared/iban-pipe';
import { LoadError } from '../../shared/load-error';
import { AccountApi } from '../account/account-api';
import { ACCOUNT_NAMES, AccountResponse } from '../account/models';
import { CardApi } from './card-api';
import { CardTile } from './card-tile';
import { CARD_ACTION_LABELS, CardResponse } from './models';

interface CardGroup {
  readonly account: AccountResponse;
  readonly cards: readonly CardResponse[];
  // Set when the cards of this account could not be read: the other groups stay on the page
  readonly error?: unknown;
}

// /cards: every card of the customer, grouped by the account it belongs to. The API reads cards per
// account, so the accounts come first and then one request for each. Issuing and changing a card
// happens on the account page, which each group links to
@Component({
  selector: 'iv-card-list',
  imports: [CardTile, IbanPipe, LoadError, MatButton, MatProgressBar, RouterLink],
  templateUrl: './card-list.html',
  styleUrl: './card-list.scss',
})
export class CardList {
  private readonly session = inject(Session);
  private readonly cardApi = inject(CardApi);

  protected readonly accounts = inject(AccountApi).accountsOf(
    computed(() => this.session.claims()?.sub),
  );
  // The cards of every account, read again whenever the accounts are. Accounts without cards stay out,
  // and an account whose cards fail keeps its own error instead of hiding the rest
  private readonly read = resource({
    params: () => (this.accounts.hasValue() ? this.accounts.value() : undefined),
    loader: async ({ params }): Promise<readonly CardGroup[]> => {
      const groups = await Promise.all(
        params.map(async (account): Promise<CardGroup> => {
          try {
            return { account, cards: await this.cardApi.listOf(account.iban) };
          } catch (error) {
            return { account, cards: [], error };
          }
        }),
      );
      return groups.filter((group) => group.error !== undefined || group.cards.length > 0);
    },
  });

  protected readonly accountNames = ACCOUNT_NAMES;
  protected readonly actionLabels = CARD_ACTION_LABELS;
  protected readonly loading = computed(() => this.accounts.isLoading() || this.read.isLoading());
  protected readonly error = computed(() => this.accounts.error() ?? this.read.error());
  protected readonly groups = computed(() => (this.read.hasValue() ? this.read.value() : undefined));

  // Tries again where it failed: the accounts, or the cards of the accounts already known
  protected retry(): void {
    if (this.accounts.error()) {
      this.accounts.reload();
    } else {
      this.read.reload();
    }
  }
}
