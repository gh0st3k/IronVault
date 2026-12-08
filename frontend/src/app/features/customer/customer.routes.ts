import { Routes } from '@angular/router';
import { Profile } from './profile';

// Mounted at /profile by app.routes.ts, for customers only: it opens their own profile
export default [
  { path: '', title: $localize`:@@profile.title:Profile`, component: Profile },
] satisfies Routes;
