import { InjectionToken } from '@angular/core';

// Today, behind a token so a test can fix the date. The bank pays a standing order on a day of the
// month, so what the page shows depends on which day it is
export const TODAY = new InjectionToken<() => Date>('TODAY', { factory: () => () => new Date() });

// A date as the API writes it, "2026-12-07", counted in UTC like the bank's own job: around midnight
// the browser's day can be another one
export function utcDate(today: Date): string {
  return today.toISOString().slice(0, 10);
}
