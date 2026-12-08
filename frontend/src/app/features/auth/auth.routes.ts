import { Routes } from '@angular/router';
import { Login } from './login';

// Mounted at /login by app.routes.ts, outside the shell: nobody is logged in yet on this page
export default [
  { path: '', title: $localize`:@@login.title:Log in`, component: Login },
] satisfies Routes;
