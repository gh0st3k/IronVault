import { Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Brand } from '../../shared/brand';

// The bar over the hero: the name, the sections on a wide screen, and the way in: the log in link and a
// Register pill. The QR card is in the hero, under the bar
@Component({
  selector: 'iv-landing-header',
  imports: [Brand, RouterLink],
  templateUrl: './landing-header.html',
  styleUrl: './landing-header.scss',
})
export class LandingHeader {
  readonly wide = input(false);
}
