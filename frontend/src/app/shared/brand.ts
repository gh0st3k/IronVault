import { Component } from '@angular/core';

// The IronVault mark: the vault wheel and the name, both in the text color of whatever holds them, so the
// mark is white on the iron frame and ink on white paper. Blue stays for links and focus
@Component({
  selector: 'iv-brand',
  template: `
    <svg class="dial" viewBox="0 0 24 24" aria-hidden="true" focusable="false">
      <circle cx="12" cy="12" r="10" />
      <circle cx="12" cy="12" r="3.5" />
      <path d="M12 2v6.5M12 15.5V22M2 12h6.5M15.5 12H22" />
    </svg>
    <span class="name">IronVault</span>
  `,
  styles: `
    :host {
      display: inline-flex;
      align-items: center;
      gap: var(--iv-space-3);
    }

    .dial {
      width: calc(var(--iv-icon-size) + var(--iv-space-1));
      height: calc(var(--iv-icon-size) + var(--iv-space-1));
      fill: none;
      stroke: currentColor;
      stroke-width: 2;
    }

    .name {
      font-size: var(--iv-font-size-lg);
      font-weight: var(--iv-font-weight-strong);
      letter-spacing: 0.01em;
    }
  `,
})
export class Brand {}
