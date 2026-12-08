import { Routes } from '@angular/router';
import { TransferForm } from './transfer-form';

// Mounted at /transfers by app.routes.ts: /transfers/new?from=<iban> starts a transfer
export default [
  { path: 'new', title: $localize`:@@transfer.title:New transfer`, component: TransferForm },
  { path: '', pathMatch: 'full', redirectTo: 'new' },
] satisfies Routes;
