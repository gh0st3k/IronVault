import { Component, input } from '@angular/core';

// The QR code that opens the page on a phone, on a white card with what it is for under it. The landing
// page shows the same card wherever it offers it, so it looks the same each time
@Component({
  selector: 'iv-qr-card',
  template: `
    <figure class="qr-card">
      @if (qr()) {
        <img
          [src]="qr()"
          i18n-alt="@@landing.qr.alt"
          alt="QR code to open IronVault on your phone"
        />
      } @else {
        <div class="qr-wait" aria-hidden="true"></div>
      }
      <figcaption i18n="@@landing.qr.caption">Scan to try it on your phone</figcaption>
    </figure>
  `,
  styles: `
    :host {
      display: block;
    }

    .qr-card {
      margin: 0;
      padding: var(--iv-space-5);
      border-radius: var(--iv-radius-media);
      background: var(--iv-color-surface);
      color: var(--iv-color-ink);
      text-align: center;
    }

    img,
    .qr-wait {
      display: block;
      width: var(--iv-qr-large);
      height: var(--iv-qr-large);
      margin-inline: auto;
    }

    figcaption {
      margin-top: var(--iv-space-4);
      font-size: var(--iv-font-size-sm);
      font-weight: var(--iv-font-weight-strong);
    }
  `,
})
export class QrCard {
  // The code as a data URL, empty until the page has drawn it
  readonly qr = input('');
}
