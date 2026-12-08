import { Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Brand } from '../../shared/brand';
import { LanguagePicker } from '../../shared/language-picker';

// The bar over the hero: the name, the sections on a large screen, the language and the way in: the log in
// link and, from a wide screen on, a Register pill. The QR card is in the hero, under the bar
@Component({
  selector: 'iv-landing-header',
  imports: [Brand, LanguagePicker, RouterLink],
  templateUrl: './landing-header.html',
  styleUrl: './landing-header.scss',
})
export class LandingHeader {
  readonly wide = input(false);
}
