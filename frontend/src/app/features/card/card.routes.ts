import { Routes } from '@angular/router';
import { CardList } from './card-list';

// Mounted at /cards by app.routes.ts and loaded the first time the user opens the section
export default [{ path: '', title: 'Cards', component: CardList }] satisfies Routes;
