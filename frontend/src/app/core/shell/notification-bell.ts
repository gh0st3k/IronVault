import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, computed, inject } from '@angular/core';
import { MatBadge } from '@angular/material/badge';
import { MatIconButton } from '@angular/material/button';
import { MatIcon } from '@angular/material/icon';
import { MatMenu, MatMenuItem, MatMenuTrigger } from '@angular/material/menu';
import { RouterLink } from '@angular/router';
import { IbanPipe } from '../../shared/iban-pipe';
import { Session } from '../auth/session';
import { Notifications } from '../notifications/notifications';

// The bell at the right of the top bar, for customers: how many transfers they received that they
// have not seen, and a menu with the last 20 of this browser session. Opening the menu is seeing them.
// Injecting the service here is what starts the stream for a logged-in customer
@Component({
  selector: 'iv-notification-bell',
  imports: [
    CurrencyPipe,
    DatePipe,
    IbanPipe,
    MatBadge,
    MatIcon,
    MatIconButton,
    MatMenu,
    MatMenuItem,
    MatMenuTrigger,
    RouterLink,
  ],
  template: `
    @if (!session.isAdmin()) {
      <button
        matIconButton
        type="button"
        [attr.aria-label]="label()"
        [matMenuTriggerFor]="menu"
        (menuOpened)="notifications.markAllRead()"
        [matBadge]="notifications.unread()"
        [matBadgeHidden]="notifications.unread() === 0"
      >
        <mat-icon>notifications</mat-icon>
      </button>
      <mat-menu #menu="matMenu" xPosition="before" class="bell-menu">
        @for (notice of notifications.items(); track notice.id) {
          <a mat-menu-item class="entry" [routerLink]="['/accounts', notice.ownIban]">
            <mat-icon aria-hidden="true">{{
              notice.direction === 'received' ? 'south_west' : 'north_east'
            }}</mat-icon>
            <span class="entry__text">
              <span class="entry__line">
                <span class="entry__what">
                  @if (notice.direction === 'received') {
                    <ng-container i18n="@@bell.received">Received</ng-container>
                  } @else {
                    <ng-container i18n="@@bell.sent">Sent</ng-container>
                  }
                </span>
                <span
                  class="iv-amount"
                  [class.iv-amount--credit]="notice.direction === 'received'"
                  >{{ notice.amount | currency: notice.currency }}</span
                >
              </span>
              <span class="entry__line entry__quiet">
                <span class="iv-figures">
                  @if (notice.direction === 'received') {
                    <ng-container i18n="@@bell.from"
                      >from {{ notice.otherIban | iban }}</ng-container
                    >
                  } @else {
                    <ng-container i18n="@@bell.to">to {{ notice.otherIban | iban }}</ng-container>
                  }
                </span>
                <time [attr.datetime]="notice.completedAt">{{
                  notice.completedAt | date: 'short'
                }}</time>
              </span>
            </span>
          </a>
        } @empty {
          <div mat-menu-item disabled class="entry" i18n="@@bell.none">No notifications yet</div>
        }
      </mat-menu>
    }
  `,
  styles: `
    .entry__text {
      display: flex;
      flex-direction: column;
      gap: var(--iv-space-1);
    }

    // On a phone the menu is narrower than a line: the amount or the time then go below
    .entry__line {
      display: flex;
      flex-wrap: wrap;
      align-items: baseline;
      justify-content: space-between;
      column-gap: var(--iv-space-4);
    }

    .entry__what {
      font-weight: var(--iv-font-weight-medium);
    }

    .entry__quiet {
      color: var(--iv-color-slate);
      font-size: var(--iv-font-size-sm);
    }
  `,
})
export class NotificationBell {
  protected readonly session = inject(Session);
  protected readonly notifications = inject(Notifications);
  // What a screen reader calls the bell: "Notifications, 2 unread"
  protected readonly label = computed(
    () => $localize`:@@bell.label:Notifications, ${this.notifications.unread()}:unread: unread`,
  );
}
