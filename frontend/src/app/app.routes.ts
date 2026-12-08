import { Routes } from '@angular/router';
import { adminGuard, customerGuard, guestGuard, loggedInGuard, visitorGuard } from './core/auth/guards';

// Each feature brings its own routes file, loaded only when the user first opens that section, so
// work on a feature never needs to touch this file
export const routes: Routes = [
  {
    // Only for someone not logged in: an open session goes to its home page instead
    path: 'login',
    canMatch: [guestGuard],
    loadChildren: () => import('./features/auth/auth.routes'),
  },
  {
    // Registering is for visitors too; a customer already logged in goes to their home page
    path: 'register',
    canMatch: [guestGuard],
    loadChildren: () => import('./features/customer/register.routes'),
  },
  {
    // The public page for visitors. For someone logged in the guard says no and "/" falls through to
    // the shell below, which sends them on to their accounts
    path: '',
    pathMatch: 'full',
    canMatch: [visitorGuard],
    title: $localize`:@@landing.pageTitle:Every euro, accounted for`,
    loadComponent: () => import('./features/landing/landing').then((m) => m.Landing),
  },
  {
    // Everything inside the shell needs someone logged in; anyone else lands on /login. The shell
    // itself is lazy too, so the login page does not download the frame it does not show
    path: '',
    loadComponent: () => import('./core/shell/shell').then((m) => m.Shell),
    canMatch: [loggedInGuard],
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'accounts' },
      { path: 'accounts', loadChildren: () => import('./features/account/account.routes') },
      // Cards, transactions and transfers start from the accounts of the customer logged in. The
      // administrator has none, and is sent to the home page: these are the customers' own pages
      {
        path: 'cards',
        canMatch: [customerGuard],
        loadChildren: () => import('./features/card/card.routes'),
      },
      {
        path: 'transactions',
        canMatch: [customerGuard],
        loadChildren: () => import('./features/transaction/transaction.routes'),
      },
      {
        path: 'transfers',
        canMatch: [customerGuard],
        loadChildren: () => import('./features/transaction/transfer.routes'),
      },
      { path: 'exchange', loadChildren: () => import('./features/exchange/exchange.routes') },
      {
        // The administrator's own page: a customer who types the address is sent to the home page
        path: 'audit-log',
        canMatch: [adminGuard],
        loadChildren: () => import('./features/audit/audit.routes'),
      },
      {
        // The customer's own record: the administrator has none, and is sent to the home page
        path: 'profile',
        canMatch: [customerGuard],
        loadChildren: () => import('./features/customer/customer.routes'),
      },
    ],
  },
  { path: '**', redirectTo: '' },
];
