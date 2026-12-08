import { Routes } from '@angular/router';
import { AuditLog } from './audit-log';

// Mounted at /audit-log by app.routes.ts, for the administrator only, and loaded the first time the
// page is opened
export default [
  { path: '', title: $localize`:@@audit.title:Audit log`, component: AuditLog },
] satisfies Routes;
