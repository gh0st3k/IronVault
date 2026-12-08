import { DOCUMENT } from '@angular/common';
import { Component, DestroyRef, inject, signal, Signal } from '@angular/core';
import { AccessCards } from './access-cards';
import { CardFan } from './card-fan';
import { LandingClosing } from './landing-closing';
import { LandingFooter } from './landing-footer';
import { LandingHeader } from './landing-header';
import { LandingHero } from './landing-hero';
import { LandingSecurity } from './landing-security';
import { SendScene } from './send-scene';
import { StatementSheet } from './statement-sheet';

// 900 px at the default font size. Below it, or when the visitor asked for less motion, the page
// shows the poster only: no video is downloaded or played
const WIDE_SCREEN = '(min-width: 56.25em)';
const REDUCED_MOTION = '(prefers-reduced-motion: reduce)';

// Pixels of the QR image itself; the header and the closing section draw it smaller
const QR_PIXELS = 352;

// A signal that follows a media query while the component lives
function mediaQuery(query: string): Signal<boolean> {
  const view = inject(DOCUMENT).defaultView;
  const list = view?.matchMedia?.(query);
  const matches = signal(list?.matches ?? false);
  if (list) {
    const update = (event: MediaQueryListEvent) => matches.set(event.matches);
    list.addEventListener('change', update);
    inject(DestroyRef).onDestroy(() => list.removeEventListener('change', update));
  }
  return matches.asReadonly();
}

// The public page at "/": what IronVault is and a way in, for someone not logged in. It only decides what
// depends on the visitor (screen, motion, the QR) and hands it to the sections, one component each
@Component({
  selector: 'iv-landing',
  imports: [
    AccessCards,
    CardFan,
    LandingClosing,
    LandingFooter,
    LandingHeader,
    LandingHero,
    LandingSecurity,
    SendScene,
    StatementSheet,
  ],
  templateUrl: './landing.html',
  styleUrl: './landing.scss',
})
export class Landing {
  protected readonly wide = mediaQuery(WIDE_SCREEN);
  private readonly reducedMotion = mediaQuery(REDUCED_MOTION);

  protected readonly videoPlays = () => this.wide() && !this.reducedMotion();

  // The address the QR code opens: wherever this page was served from, so it is right on any host
  protected readonly qr = signal('');

  constructor() {
    const origin = inject(DOCUMENT).location.origin;
    // Loaded on demand: the code that draws it is not part of the first download, nor of a phone's
    if (this.wide()) {
      // qrcode is CommonJS: the production build hands it over only as the default export, the development
      // server also by name, so the functions are taken from default when there is one
      void import('qrcode').then((module) => {
        const qrcode = module.default ?? module;
        return qrcode.toDataURL(origin, { width: QR_PIXELS, margin: 1 }).then((url) => this.qr.set(url));
      });
    }
  }
}
