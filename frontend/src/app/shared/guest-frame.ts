import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Brand } from './brand';

// The frame of the pages for someone not logged in (log in, register). From 960 px up it is split: an
// iron panel with the landing poster and its headline on the left, the page on the paper on the right.
// On a phone the panel folds away and the brand stays as a small bar above the page. The brand always
// links back to the landing page
@Component({
  selector: 'iv-guest-frame',
  imports: [Brand, RouterLink],
  template: `
    <aside class="panel">
      <img class="poster" src="landing/hero.jpg" alt="" />
      <p class="headline">Every euro, accounted for.</p>
      <a class="back" routerLink="/">Back to the home page</a>
    </aside>
    <header class="bar">
      <a class="home" routerLink="/" aria-label="IronVault, back to the home page">
        <iv-brand />
      </a>
    </header>
    <main class="paper">
      <ng-content />
    </main>
  `,
  styles: `
    :host {
      display: grid;
      grid-template-areas: 'panel paper';
      grid-template-columns: minmax(0, 2fr) minmax(0, 3fr);
      min-height: 100dvh;
      --iv-focus-color: var(--iv-color-brass-bright);
    }

    .panel {
      position: sticky;
      top: 0;
      display: flex;
      flex-direction: column;
      justify-content: flex-end;
      gap: var(--iv-space-5);
      box-sizing: border-box;
      grid-area: panel;
      align-self: start;
      height: 100dvh;
      padding: var(--iv-space-7) var(--iv-space-6);
      overflow: hidden;
      background: var(--iv-color-iron);
      color: var(--iv-color-on-media);

      /* The same veil as the landing hero, so the headline reads on any part of the photo */
      &::after {
        content: '';
        position: absolute;
        inset: 0;
        background: linear-gradient(
          to bottom,
          var(--iv-color-overlay-clear),
          var(--iv-color-overlay-end)
        );
      }
    }

    .poster {
      position: absolute;
      inset: 0;
      width: 100%;
      height: 100%;
      object-fit: cover;
    }

    .headline,
    .back {
      position: relative;
      z-index: 1;
      margin: 0;
    }

    .headline {
      max-width: 12ch;
      font-size: var(--iv-guest-headline-size);
      font-weight: var(--iv-font-weight-bold);
      line-height: 0.98;
      letter-spacing: -0.03em;
    }

    .back {
      width: fit-content;
      color: var(--iv-color-on-media);
      font-weight: var(--iv-font-weight-medium);
      text-decoration: underline;
      text-underline-offset: var(--iv-space-1);
    }

    /* On the poster the bar has no background: the brand sits on the photo, top left */
    .bar {
      position: absolute;
      z-index: 1;
      top: 0;
      left: 0;
      display: flex;
      align-items: center;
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

    a:focus-visible {
      outline: var(--iv-focus-width) solid var(--iv-focus-color);
      outline-offset: var(--iv-space-1);
    }

    .paper {
      display: grid;
      grid-area: paper;
      place-items: center;
      padding: var(--iv-space-7) var(--iv-space-6);
    }

    /* The same breakpoint as the shell (59.99em is 959.98 px at the default font size) */
    @media (max-width: 59.99em) {
      :host {
        grid-template-areas:
          'bar'
          'paper';
        grid-template-columns: minmax(0, 1fr);
        grid-template-rows: var(--iv-topbar-height) 1fr;
      }

      .panel {
        display: none;
      }

      .bar {
        position: static;
        grid-area: bar;
        background: var(--iv-color-iron);
        padding-inline: var(--iv-space-4);
      }

      /* A phone starts the form under the bar instead of floating it in the middle */
      .paper {
        place-items: start center;
        padding: var(--iv-space-5) var(--iv-space-4);
      }
    }
  `,
})
export class GuestFrame {}
