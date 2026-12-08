import { CurrencyPipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatButton } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIcon } from '@angular/material/icon';
import { MatProgressBar } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { map } from 'rxjs';
import { problemMessage } from '../../core/problem-detail';
import { ConfirmData, ConfirmDialog } from '../../shared/confirm-dialog';
import { IbanPipe } from '../../shared/iban-pipe';
import { LoadError } from '../../shared/load-error';
import { CardApi } from './card-api';
import { CardTile } from './card-tile';
import {
  CARD_ACTION_LABELS,
  CARD_STATUS_LABELS,
  CARD_TYPE_LABELS,
  cardChanged,
  CardResponse,
  CardStatus,
  lastFour,
} from './models';

// /cards/:id: one card, with its account, its limit and what is left of it today, and what the owner
// may do with it. The API decides what is allowed; a refusal shows its detail
@Component({
  selector: 'iv-card-detail',
  imports: [
    CardTile,
    CurrencyPipe,
    IbanPipe,
    LoadError,
    MatButton,
    MatIcon,
    MatProgressBar,
    RouterLink,
  ],
  templateUrl: './card-detail.html',
  styleUrl: './card-detail.scss',
})
export class CardDetail {
  private readonly api = inject(CardApi);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);

  // Not a whole number (an address typed by hand): nothing is asked and the page says so
  protected readonly id = toSignal(
    inject(ActivatedRoute).paramMap.pipe(
      map((params) => {
        const id = Number(params.get('id'));
        return Number.isSafeInteger(id) && id > 0 ? id : undefined;
      }),
    ),
  );
  protected readonly card = this.api.get(this.id);
  protected readonly limit = this.api.dailyLimit(this.id);

  protected readonly typeLabels = CARD_TYPE_LABELS;
  protected readonly statusLabels = CARD_STATUS_LABELS;
  protected readonly actionLabels = CARD_ACTION_LABELS;
  protected readonly loading = computed(() => this.card.isLoading() || this.limit.isLoading());
  protected readonly error = computed(() => this.card.error() ?? this.limit.error());
  // The detail of the API when an action fails
  protected readonly problem = signal('');
  protected readonly busy = signal(false);

  // Tries again only what failed
  protected retry(): void {
    if (this.card.error()) {
      this.card.reload();
    }
    if (this.limit.error()) {
      this.limit.reload();
    }
  }

  // A double click must not stack a second dialog: confirming it would cancel a cancelled card, a 409
  private asking = false;

  protected askToCancel(card: CardResponse): void {
    if (this.asking) {
      return;
    }
    this.asking = true;
    this.dialog
      .open<ConfirmDialog, ConfirmData, boolean>(ConfirmDialog, {
        data: {
          title: $localize`:@@card.cancel.title:Cancel this card?`,
          message: $localize`:@@card.cancel.message:The card ending ${lastFour(card.maskedNumber)}:last4: will be cancelled. This is final and cannot be undone: a cancelled card can never be used or unblocked again.`,
          confirm: $localize`:@@card.cancel:Cancel card`,
          dismiss: $localize`:@@card.keep:Keep card`,
        },
        width: '28rem',
      })
      .afterClosed()
      .subscribe((confirmed) => {
        this.asking = false;
        if (confirmed) {
          void this.change(card, 'CANCELLED');
        }
      });
  }

  protected async change(card: CardResponse, status: CardStatus): Promise<void> {
    if (this.busy()) {
      return;
    }
    this.problem.set('');
    this.busy.set(true);
    try {
      await this.api.changeStatus(card.id, status);
      this.snackBar.open(cardChanged(card, status), $localize`:@@action.dismiss:Dismiss`, {
        duration: 8000,
      });
    } catch (error) {
      this.problem.set(problemMessage(error));
    } finally {
      this.busy.set(false);
      // The state of the card may have changed whether or not the request worked
      this.card.reload();
      this.limit.reload();
    }
  }
}
