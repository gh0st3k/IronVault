import { Component, computed, inject, signal } from '@angular/core';
import { MatIconButton } from '@angular/material/button';
import { MatDivider } from '@angular/material/divider';
import { MatIcon } from '@angular/material/icon';
import { MatMenu, MatMenuItem, MatMenuTrigger } from '@angular/material/menu';
import { Router, RouterLink } from '@angular/router';
import { CustomerApi } from '../../features/customer/customer-api';
import { Session } from '../auth/session';

// The menu at the right of the top bar: who is using the app, and the way in or out
@Component({
  selector: 'iv-user-menu',
  imports: [MatDivider, MatIcon, MatIconButton, MatMenu, MatMenuItem, MatMenuTrigger, RouterLink],
  template: `
    <button
      matIconButton
      type="button"
      i18n-aria-label="@@userMenu.label"
      aria-label="User menu"
      [matMenuTriggerFor]="menu"
    >
      <mat-icon>account_circle</mat-icon>
    </button>
    <mat-menu #menu="matMenu" xPosition="before">
      @if (session.loggedIn()) {
        <div class="who">
          <!-- A session restored after a reload does not know the email: the token does not carry it,
               so a customer's is read from their record -->
          @if (email(); as email) {
            <span class="who__email">{{ email }}</span>
          }
          <span class="who__role">{{ role() }}</span>
        </div>
        <mat-divider />
        <!-- The administrator is no customer: there is no record to show -->
        @if (!session.isAdmin()) {
          <a mat-menu-item routerLink="/profile">
            <mat-icon aria-hidden="true">person</mat-icon>
            <span i18n="@@profile.title">Profile</span>
          </a>
        }
        <button mat-menu-item type="button" [disabled]="loggingOut()" (click)="logOut()">
          <mat-icon aria-hidden="true">logout</mat-icon>
          <span i18n="@@userMenu.logout">Log out</span>
        </button>
      } @else {
        <a mat-menu-item routerLink="/login">
          <mat-icon aria-hidden="true">login</mat-icon>
          <span i18n="@@login.title">Log in</span>
        </a>
      }
    </mat-menu>
  `,
  styles: `
    .who {
      display: flex;
      flex-direction: column;
      padding: var(--iv-space-3) var(--iv-space-4);
    }

    .who__email {
      color: var(--iv-color-ink);
      font-weight: var(--iv-font-weight-medium);
    }

    .who__role {
      color: var(--iv-color-slate);
      font-size: var(--iv-font-size-sm);
    }
  `,
})
export class UserMenu {
  protected readonly session = inject(Session);
  private readonly router = inject(Router);

  // Only a customer whose session does not know the email asks for it: the administrator has no record
  private readonly record = inject(CustomerApi).customer(() =>
    this.session.loggedIn() && !this.session.isAdmin() && this.session.email() === null
      ? this.session.claims()?.sub
      : undefined,
  );
  protected readonly email = computed(
    () => this.session.email() ?? (this.record.hasValue() ? this.record.value().email : null),
  );

  protected readonly role = computed(() =>
    this.session.isAdmin()
      ? $localize`:@@role.admin:Administrator`
      : $localize`:@@role.customer:Customer`,
  );
  // One logout at a time: a double click must not send the request twice
  protected readonly loggingOut = signal(false);

  protected async logOut(): Promise<void> {
    if (this.loggingOut()) {
      return;
    }
    this.loggingOut.set(true);
    try {
      await this.session.logout();
      await this.router.navigateByUrl('/login');
    } finally {
      this.loggingOut.set(false);
    }
  }
}
