import { Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Brand } from '../../shared/brand';

// The bar over the hero: the name, the sections and the way in. On a wide screen the way in is the log in
// link and a card with a QR code; on a phone, where the QR is no use, it is a Register pill
@Component({
  selector: 'iv-landing-header',
  imports: [Brand, RouterLink],
  templateUrl: './landing-header.html',
  styleUrl: './landing-header.scss',
})
export class LandingHeader {
  readonly wide = input(false);
  // The QR code as a data URL, empty until it has been drawn
  readonly qr = input('');
}
