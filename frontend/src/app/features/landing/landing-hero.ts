import { Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { QrCard } from './qr-card';

// The first screen: the video full bleed, the headline and the way in at the bottom left and, on a wide
// screen, the QR card at the bottom right, on the same line. The poster is always there; the video is laid
// over it only when the page decided it may play
@Component({
  selector: 'iv-landing-hero',
  imports: [QrCard, RouterLink],
  templateUrl: './landing-hero.html',
  styleUrl: './landing-hero.scss',
})
export class LandingHero {
  readonly video = input(false);
  readonly wide = input(false);
  // The QR code as a data URL, empty until the page has drawn it
  readonly qr = input('');
}
