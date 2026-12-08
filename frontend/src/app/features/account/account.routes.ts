import { inject } from '@angular/core';
import { CanMatchFn, Routes } from '@angular/router';
import { Session } from '../../core/auth/session';
import { AccountDetail } from './account-detail';
import { AccountList } from './account-list';
import { CustomerDirectory } from './customer-directory';

// Picks the page of /accounts by role: false lets the router try the next route, the customer's list
const isAdmin: CanMatchFn = () => inject(Session).isAdmin();

// Mounted at /accounts by app.routes.ts and loaded the first time the user opens the section
export default [
  {
    path: '',
    title: $localize`:@@accounts.title:Accounts`,
    canMatch: [isAdmin],
    component: CustomerDirectory,
  },
  { path: '', title: $localize`:@@accounts.title:Accounts`, component: AccountList },
  { path: ':iban', title: $localize`:@@account.pageTitle:Account`, component: AccountDetail },
] satisfies Routes;
