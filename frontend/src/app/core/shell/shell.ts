import { BreakpointObserver } from '@angular/cdk/layout';
import { Component, computed, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatIconButton } from '@angular/material/button';
import { MatIcon } from '@angular/material/icon';
import { MatSidenav, MatSidenavContainer, MatSidenavContent } from '@angular/material/sidenav';
import { MatToolbar } from '@angular/material/toolbar';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { map } from 'rxjs';
import { Brand } from '../../shared/brand';
import { LanguagePicker } from '../../shared/language-picker';
import { Session } from '../auth/session';
import { NotificationBell } from './notification-bell';
import { UserMenu } from './user-menu';

interface NavItem {
  readonly label: string;
  readonly path: string;
  readonly icon: string;
  // An entry for the administrator alone. Its route has adminGuard as well: hiding the link only
  // keeps a customer from seeing a page they cannot open
  readonly adminOnly?: boolean;
  // An entry for customers alone: its page reads the accounts of the customer logged in, and the
  // administrator is not one. Its route has customerGuard as well
  readonly customerOnly?: boolean;
}

// One entry per section of the bank; each path is the lazy route of a feature folder in app.routes.ts
const NAV_ITEMS: readonly NavItem[] = [
  { label: $localize`:@@accounts.title:Accounts`, path: '/accounts', icon: 'account_balance' },
  {
    label: $localize`:@@cards.title:Cards`,
    path: '/cards',
    icon: 'credit_card',
    customerOnly: true,
  },
  {
    label: $localize`:@@transactions.title:Transactions`,
    path: '/transactions',
    icon: 'swap_horiz',
    customerOnly: true,
  },
  { label: $localize`:@@exchange.title:Exchange`, path: '/exchange', icon: 'currency_exchange' },
  {
    label: $localize`:@@audit.title:Audit log`,
    path: '/audit-log',
    icon: 'fact_check',
    adminOnly: true,
  },
];

// Below this width the rail folds away behind a menu button (README, "Layout")
const NARROW_VIEWPORT = '(max-width: 959.98px)';

// The frame around every page of a logged-in user: the iron top bar, the iron rail with the sections
// and the paper area where the router puts the page
@Component({
  selector: 'iv-shell',
  imports: [
    Brand,
    LanguagePicker,
    MatIcon,
    MatIconButton,
    MatSidenav,
    MatSidenavContainer,
    MatSidenavContent,
    MatToolbar,
    NotificationBell,
    RouterLink,
    RouterLinkActive,
    RouterOutlet,
    UserMenu,
  ],
  templateUrl: './shell.html',
  styleUrl: './shell.scss',
  host: { '[class.narrow]': 'narrow()' },
})
export class Shell {
  private readonly session = inject(Session);

  protected readonly navItems = computed(() => {
    const admin = this.session.isAdmin();
    return NAV_ITEMS.filter((item) => (admin ? !item.customerOnly : !item.adminOnly));
  });

  protected readonly narrow = toSignal(
    inject(BreakpointObserver)
      .observe(NARROW_VIEWPORT)
      .pipe(map((state) => state.matches)),
    { initialValue: false },
  );

  // On a narrow screen the rail covers the page, so it closes once a section is chosen
  protected closeRailIfOver(rail: MatSidenav): void {
    if (this.narrow()) {
      rail.close();
    }
  }
}
