import { Routes } from '@angular/router';
import { TransactionHistory } from './transaction-history';

// Mounted at /transactions by app.routes.ts and loaded the first time the user opens the section
export default [
  { path: '', title: $localize`:@@transactions.title:Transactions`, component: TransactionHistory },
] satisfies Routes;
