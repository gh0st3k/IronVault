import { Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { QrCard } from './qr-card';

// The last ask, on paper: the offer, the Register pill and, on a wide screen, the QR card again
@Component({
  selector: 'iv-landing-closing',
  imports: [QrCard, RouterLink],
  templateUrl: './landing-closing.html',
  styleUrl: './landing-closing.scss',
})
export class LandingClosing {
  readonly wide = input(false);
  // The same data URL the header shows: the page draws the code once
  readonly qr = input('');
}
