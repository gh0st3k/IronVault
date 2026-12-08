import { Component, computed, inject, input, linkedSignal, signal } from '@angular/core';
import { MatButton } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIcon } from '@angular/material/icon';
import { MatProgressBar } from '@angular/material/progress-bar';
import { MatSnackBar } from '@angular/material/snack-bar';
import { RouterLink } from '@angular/router';
import { Session } from '../../core/auth/session';
import { problemMessage } from '../../core/problem-detail';
import { ConfirmData, ConfirmDialog } from '../../shared/confirm-dialog';
import { LoadError } from '../../shared/load-error';
import { AccountResponse } from '../account/models';
import { CardApi } from './card-api';
import { CardTile } from './card-tile';
import { CARD_ACTION_LABELS, cardChanged, CardResponse, CardStatus, lastFour } from './models';

// The cards section of the account page: the cards of one account as tiles, with what the owner may do
// with each one. The API decides what is allowed (a cancelled card is final); the buttons only offer
// what makes sense, and a refusal shows the detail of the API
@Component({
  selector: 'iv-account-cards',
  imports: [CardTile, LoadError, MatButton, MatIcon, MatProgressBar, RouterLink],
  templateUrl: './account-cards.html',
  styleUrl: './account-cards.scss',
})
export class AccountCards {
  readonly account = input.required<AccountResponse>();

  protected readonly isAdmin = inject(Session).isAdmin;

  private readonly api = inject(CardApi);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);

  // The page hands over a new account object after every balance change. Its IBAN is the same text,
  // so the cards are not read again for that, and the tiles and the focus stay in place
  private readonly iban = computed(() => this.account().iban);
  protected readonly cards = this.api.cardsOf(this.iban);
  // The detail of the API when an action fails. The page is reused from one account to the next, so
  // it starts again with each account
  protected readonly problem = linkedSignal({ source: () => this.account().iban, computation: () => '' });
  protected readonly issuing = signal(false);
  protected readonly actionLabels = CARD_ACTION_LABELS;
  // The card whose request is on its way: the buttons of every card wait for the answer, since only one
  // request runs at a time
  protected readonly busyId = signal<number | undefined>(undefined);

  protected async issue(): Promise<void> {
    if (this.issuing()) {
      return;
    }
    const iban = this.account().iban;
    this.problem.set('');
    this.issuing.set(true);
    try {
      const issued = await this.api.issue(iban);
      this.snackBar.open(
        $localize`:@@card.issued:Card ending ${lastFour(issued.maskedNumber)}:last4: is issued.`,
        $localize`:@@action.dismiss:Dismiss`,
        { duration: 8000 },
      );
      this.cards.reload();
    } catch (error) {
      if (this.account().iban === iban) {
        this.problem.set(problemMessage(error));
      }
    } finally {
      this.issuing.set(false);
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
    if (this.busyId() !== undefined) {
      return;
    }
    const iban = this.account().iban;
    this.problem.set('');
    this.busyId.set(card.id);
    try {
      await this.api.changeStatus(card.id, status);
      this.snackBar.open(cardChanged(card, status), $localize`:@@action.dismiss:Dismiss`, {
        duration: 8000,
      });
    } catch (error) {
      if (this.account().iban === iban) {
        this.problem.set(problemMessage(error));
      }
    } finally {
      this.busyId.set(undefined);
      // The state of the card may have changed whether or not the request worked
      this.cards.reload();
    }
  }
}
