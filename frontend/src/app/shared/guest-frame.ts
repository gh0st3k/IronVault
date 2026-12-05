import { Component } from '@angular/core';
import { Brand } from './brand';

// The frame of the pages for someone not logged in (log in, register): the iron bar with the brand,
// the iron rail still empty, and the page on the paper. Below 960 px the rail folds away, as in the
// shell
@Component({
  selector: 'iv-guest-frame',
  imports: [Brand],
  template: `
    <header class="bar">
      <iv-brand />
    </header>
    <div class="rail"></div>
    <main class="paper">
      <ng-content />
    </main>
  `,
  styles: `
    :host {
      display: grid;
      grid-template-areas:
        'bar bar'
        'rail paper';
      grid-template-columns: var(--iv-rail-width) 1fr;
      grid-template-rows: var(--iv-topbar-height) 1fr;
      min-height: 100dvh;
    }

    .bar {
      display: flex;
      grid-area: bar;
      align-items: center;
      padding-inline: var(--iv-space-5);
      background: var(--iv-color-iron);
      color: var(--iv-color-on-iron);
    }

    .rail {
      grid-area: rail;
      background: var(--iv-color-iron);
    }

    .paper {
      display: flex;
      grid-area: paper;
      justify-content: center;
      padding: var(--iv-space-7) var(--iv-space-4);
    }

    /* The same breakpoint as the shell (59.99em is 959.98 px at the default font size) */
    @media (max-width: 59.99em) {
      :host {
        grid-template-areas:
          'bar'
          'paper';
        grid-template-columns: 1fr;
      }

      .bar {
        padding-inline: var(--iv-space-4);
      }

      .rail {
        display: none;
      }

      .paper {
        padding: var(--iv-space-5) var(--iv-space-4);
      }
    }
  `,
})
export class GuestFrame {}
