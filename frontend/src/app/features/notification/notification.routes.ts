import { Routes } from '@angular/router';
import { NotificationList } from './notification-list';

// Mounted at /notifications by app.routes.ts and loaded the first time the user opens the section
export default [
  { path: '', title: 'Notifications', component: NotificationList },
] satisfies Routes;
