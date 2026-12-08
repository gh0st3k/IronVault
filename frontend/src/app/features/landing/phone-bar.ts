import { Component, input } from '@angular/core';
import { Brand } from '../../shared/brand';

// The iron frame of the app on the phone: the status bar of the phone (time, island, signal, battery) and
// the top bar of IronVault with its bell. Drawn only, so it is hidden from screen readers
@Component({
  selector: 'iv-phone-bar',
  imports: [Brand],
  templateUrl: './phone-bar.html',
  styleUrl: './phone-bar.scss',
})
export class PhoneBar {
  // A brass dot on the bell: something new arrived
  readonly alert = input(false);
}
