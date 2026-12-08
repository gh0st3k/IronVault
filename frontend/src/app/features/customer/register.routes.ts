import { Routes } from '@angular/router';
import { Register } from './register';

// Mounted at /register by app.routes.ts, outside the shell like /login: nobody is logged in yet
export default [
  { path: '', title: $localize`:@@register.pageTitle:Register`, component: Register },
] satisfies Routes;
