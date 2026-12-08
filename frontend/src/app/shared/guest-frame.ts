import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Brand } from './brand';
import { LanguagePicker } from './language-picker';

// The frame of the pages for someone not logged in (log in, register): the brand at the top, linking back
// to the landing page, the language across from it, and the page's form on its white panel in the middle
// of a night of blurred blue light. The light is a picture only: it is fixed behind the page, so a long
// form scrolls over it
@Component({
  selector: 'iv-guest-frame',
  imports: [Brand, LanguagePicker, RouterLink],
  template: `
    <div class="backdrop" aria-hidden="true"></div>
    <header class="bar">
      <a
        class="home"
        routerLink="/"
        i18n-aria-label="@@guest.home"
        aria-label="IronVault, back to the home page"
      >
        <iv-brand />
      </a>
      <iv-language-picker class="language" />
    </header>
    <main class="stage">
      <ng-content />
    </main>
  `,
  styles: `
    :host {
      position: relative;
      isolation: isolate;
      display: flex;
      flex-direction: column;
      min-height: 100dvh;
      background: var(--iv-color-iron);
      --iv-focus-color: var(--iv-color-blue-bright);
    }

    /* Black, with a deep blue glow high on the right and a navy one low on the left. The layer is larger
       than the screen, so the blur does not fade its edges */
    .backdrop {
      position: fixed;
      inset: 0;
      z-index: -1;
      overflow: hidden;
      background: var(--iv-color-iron);

      &::before {
        content: '';
        position: absolute;
        inset: -20%;
        background:
          radial-gradient(40% 45% at 72% 22%, var(--iv-color-glow-blue), transparent),
          radial-gradient(45% 50% at 24% 82%, var(--iv-color-glow-navy), transparent);
        filter: blur(var(--iv-backdrop-blur));
      }
    }

    .bar {
      display: flex;
      align-items: center;
      flex: none;
      height: var(--iv-topbar-height);
      padding-inline: var(--iv-space-6);
      color: var(--iv-color-on-iron);
    }

    .home {
      display: inline-flex;
      border-radius: var(--iv-radius-control);
      color: inherit;
      text-decoration: none;
    }

    .language {
      margin-inline-start: auto;
    }

    a:focus-visible {
      outline: var(--iv-focus-width) solid var(--iv-focus-color);
      outline-offset: var(--iv-space-1);
    }

    /* The form keeps the middle of the screen, with room under it so it does not sit low */
    .stage {
      display: grid;
      flex: 1;
      place-items: center;
      padding: var(--iv-space-5) var(--iv-space-6) var(--iv-space-8);
    }

    /* The same breakpoint as the shell (59.99em is 959.98 px at the default font size). A phone starts the
       form under the bar instead of floating it in the middle */
    @media (max-width: 59.99em) {
      .bar {
        padding-inline: var(--iv-space-4);
      }

      .stage {
        place-items: start center;
        padding: var(--iv-space-2) var(--iv-space-4) var(--iv-space-6);
      }
    }
  `,
})
export class GuestFrame {}
