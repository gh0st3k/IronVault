import { Routes } from '@angular/router';
import { AccountDetail } from './account-detail';
import { AccountList } from './account-list';

// Mounted at /accounts by app.routes.ts and loaded the first time the user opens the section
export default [
  { path: '', title: 'Accounts', component: AccountList },
  { path: ':iban', title: 'Account', component: AccountDetail },
] satisfies Routes;
