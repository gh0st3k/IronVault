import { CurrencyPipe, NgTemplateOutlet } from '@angular/common';
import { Component, input } from '@angular/core';
import { IbanPipe } from '../../shared/iban-pipe';
import { PhoneBar } from './phone-bar';

export type SceneId = 'send' | 'get-paid' | 'every-month';

// A phone with the IronVault app on it, drawn in markup: the status bar, the iron top bar, the account
// card and the screen of the chosen scene. The three screens are always in the page and share one place;
// the chosen one fades in over the others. The tabs that choose are in the section around it
@Component({
  selector: 'iv-phone-screen',
  imports: [CurrencyPipe, IbanPipe, NgTemplateOutlet, PhoneBar],
  templateUrl: './phone-screen.html',
  styleUrl: './phone-screen.scss',
})
export class PhoneScreen {
  readonly scene = input.required<SceneId>();

  // The IBAN as the API keeps it; the pipe prints it in groups of four
  protected readonly carlaIban = 'ES9699990001430000000005';
}
