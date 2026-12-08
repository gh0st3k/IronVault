import { BreakpointObserver } from '@angular/cdk/layout';
import { inject, Signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { map } from 'rxjs';

// Below 600 px (599.98 px at the default font size) a table has no room for its columns: the pages
// that hold one show their lines as two-line rows instead
export const PHONE_VIEWPORT = '(max-width: 599.98px)';

// True while the viewport is a phone's. Call it in an injection context, such as a field initializer
export function onPhone(): Signal<boolean> {
  return toSignal(
    inject(BreakpointObserver)
      .observe(PHONE_VIEWPORT)
      .pipe(map((state) => state.matches)),
    { requireSync: true },
  );
}
