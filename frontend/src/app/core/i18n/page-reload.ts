import { DOCUMENT } from '@angular/common';
import { inject, Service } from '@angular/core';

// Reloads the page, so the app starts again in the language just chosen: $localize translates each text
// only once. A service of its own so that tests, which cannot reload, can count the reloads instead
@Service()
export class PageReload {
  private readonly location = inject(DOCUMENT).location;

  reload(): void {
    this.location.reload();
  }
}
