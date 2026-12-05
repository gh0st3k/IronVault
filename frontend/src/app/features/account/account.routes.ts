import { Routes } from '@angular/router';
import { AccountList } from './account-list';

// Mounted at /accounts by app.routes.ts and loaded the first time the user opens the section
export default [{ path: '', title: 'Accounts', component: AccountList }] satisfies Routes;
