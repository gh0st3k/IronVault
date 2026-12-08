import { Component } from '@angular/core';

// The IronVault wordmark: the name with the vault wheel as its o. Wheel and letters take the text color of
// whatever holds them, so the mark is white on the iron frame and ink on white paper; blue stays for links
// and focus. Screen readers get the name in one piece from the label: the letters around the wheel would
// read as "Ir" and "nVault"
@Component({
  selector: 'iv-brand',
  host: { role: 'img', 'aria-label': 'IronVault' },
  template: `Ir<svg class="wheel" viewBox="0 0 24 24" aria-hidden="true" focusable="false">
      <circle class="rim" cx="12" cy="12" r="9.75" />
      <circle class="hub" cx="12" cy="12" r="2.5" />
      <path d="M12 2v10M12 12v10M2 12h20" /></svg
    >nVault`,
  styles: `
    :host {
      display: inline-block;
      font-size: var(--iv-font-size-xl);
      font-weight: var(--iv-font-weight-bold);
      line-height: 1;
      letter-spacing: -0.02em;
      white-space: nowrap;
    }

    /* The box of Inter's bold o: as wide as it is tall, the x-height and its overshoot, dipping as far
       below the baseline and keeping its side bearings, so the name keeps its rhythm */
    .wheel {
      width: 0.55em;
      height: 0.55em;
      margin-inline: 0.016em 0;
      vertical-align: -0.016em;
      fill: none;
      stroke: currentColor;
      stroke-width: 2;
    }

    /* The rim is as heavy as the strokes of the letters beside it */
    .rim {
      stroke-width: 4.5;
    }

    .hub {
      fill: currentColor;
    }
  `,
})
export class Brand {}
