import { Routes } from '@angular/router';
import { Profile } from './profile';

// Mounted at /customers by app.routes.ts, like the API; for a customer it opens their own profile
export default [{ path: '', title: 'Profile', component: Profile }] satisfies Routes;
