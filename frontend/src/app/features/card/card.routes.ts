import { Routes } from '@angular/router';
import { CardDetail } from './card-detail';
import { CardList } from './card-list';

// Mounted at /cards by app.routes.ts and loaded the first time the user opens the section
export default [
  { path: '', title: 'Cards', component: CardList },
  { path: ':id', title: 'Card', component: CardDetail },
] satisfies Routes;
