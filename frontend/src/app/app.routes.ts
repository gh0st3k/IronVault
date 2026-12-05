import { Routes } from '@angular/router';
import { loggedInGuard } from './core/auth/guards';
import { Shell } from './core/shell/shell';

// Each feature brings its own routes file, loaded only when the user first opens that section, so
// work on a feature never needs to touch this file
export const routes: Routes = [
  { path: 'login', loadChildren: () => import('./features/auth/auth.routes') },
  {
    // Everything inside the shell needs someone logged in; anyone else lands on /login
    path: '',
    component: Shell,
    canMatch: [loggedInGuard],
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'accounts' },
      { path: 'accounts', loadChildren: () => import('./features/account/account.routes') },
      { path: 'cards', loadChildren: () => import('./features/card/card.routes') },
      {
        path: 'transactions',
        loadChildren: () => import('./features/transaction/transaction.routes'),
      },
      { path: 'exchange', loadChildren: () => import('./features/exchange/exchange.routes') },
      {
        path: 'notifications',
        loadChildren: () => import('./features/notification/notification.routes'),
      },
      { path: 'customers', loadChildren: () => import('./features/customer/customer.routes') },
    ],
  },
  { path: '**', redirectTo: '' },
];
