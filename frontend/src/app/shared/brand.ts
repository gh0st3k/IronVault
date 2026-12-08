import { Component } from '@angular/core';

// The IronVault wordmark: IRON VAULT in spaced capitals with the vault wheel as its O. Wheel and letters take
// the text color of whatever holds them, so the mark is white on the iron frame and ink on white paper; blue
// stays for links and focus. Screen readers get the name in one piece from the label: the letters around the
// wheel would read as "IR" and "N VAULT"
@Component({
  selector: 'iv-brand',
  host: { role: 'img', 'aria-label': 'IronVault' },
  template: `IR<svg class="wheel" viewBox="0 0 24 24" aria-hidden="true" focusable="false">
      <circle class="rim" cx="12" cy="12" r="9.75" />
      <circle class="hub" cx="12" cy="12" r="2.5" />
      <path d="M12 2v10M12 12v10M2 12h20" /></svg
    >N VAULT`,
  styles: `
    :host {
      display: inline-block;
      font-size: var(--iv-font-size-lg);
      font-weight: var(--iv-font-weight-bold);
      line-height: 1;
      letter-spacing: 0.12em;
      /* The spacing also follows the last letter: taken back, so the mark ends where its T ends */
      margin-inline-end: -0.12em;
      white-space: nowrap;
    }

    /* The box of Inter's bold capital O: the cap height and its overshoot, dipping as far below the
       baseline; the letters' spacing follows it like any other letter */
    .wheel {
      width: 0.75em;
      height: 0.75em;
      margin-inline-end: 0.12em;
      vertical-align: -0.012em;
      fill: none;
      stroke: currentColor;
      stroke-width: 1.5;
    }

    /* The rim is as heavy as the strokes of the letters beside it */
    .rim {
      stroke-width: 3.3;
    }

    .hub {
      fill: currentColor;
    }
  `,
})
export class Brand {}
