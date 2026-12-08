import { Routes } from '@angular/router';
import { ExchangeRates } from './exchange-rates';

// Mounted at /exchange by app.routes.ts and loaded the first time the user opens the section
export default [
  { path: '', title: $localize`:@@exchange.title:Exchange`, component: ExchangeRates },
] satisfies Routes;
