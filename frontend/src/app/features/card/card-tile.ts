import { CurrencyPipe } from '@angular/common';
import { Component, computed, input } from '@angular/core';
import {
  CARD_STATUS_LABELS,
  CARD_TYPE_LABELS,
  CardResponse,
  displayNumber,
  lastFour,
} from './models';

// A card as it looks in a wallet: iron with a blue chip, the masked number large, the expiry and the
// daily limit under it. Only shows: what can be done with the card is up to the page that uses it
@Component({
  selector: 'iv-card-tile',
  imports: [CurrencyPipe],
  template: `
    <article class="card" [attr.data-status]="card().status" [attr.aria-label]="label()">
      <header class="top">
        <span class="type">{{ typeLabel() }}</span>
        <span class="iv-status" [attr.data-status]="card().status">{{ statusLabel() }}</span>
      </header>
      <span class="chip" aria-hidden="true"></span>
      <span class="number iv-figures">{{ number() }}</span>
      <footer class="bottom">
        <span class="field">
          <span class="field__label" i18n="@@card.expires">Expires</span>
          <span class="expiry iv-figures">{{ card().expiry }}</span>
        </span>
        <span class="field field--end">
          <span class="field__label" i18n="@@card.dailyLimit">Daily limit</span>
          <span class="limit iv-amount">{{ card().dailyLimit | currency: currency() }}</span>
        </span>
      </footer>
    </article>
  `,
  styleUrl: './card-tile.scss',
})
export class CardTile {
  readonly card = input.required<CardResponse>();
  // The currency of the account the card belongs to: the card itself does not carry one
  readonly currency = input.required<string>();

  protected readonly number = computed(() => displayNumber(this.card().maskedNumber));
  protected readonly last4 = computed(() => lastFour(this.card().maskedNumber));
  protected readonly typeLabel = computed(() => CARD_TYPE_LABELS[this.card().type]);
  protected readonly statusLabel = computed(() => CARD_STATUS_LABELS[this.card().status]);
  // What a screen reader calls the card: "Debit card ending 5678, Blocked"
  protected readonly label = computed(
    () =>
      $localize`:@@card.tile:${this.typeLabel()}:type: ending ${this.last4()}:last4:, ${this.statusLabel()}:status:`,
  );
}
