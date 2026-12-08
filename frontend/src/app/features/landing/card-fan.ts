import { Component } from '@angular/core';
import { Brand } from '../../shared/brand';

type CardTone = 'iron' | 'blue' | 'white';

interface FanCard {
  tone: CardTone;
  lastFour: string;
  expiry: string;
}

// "Cards you control": three bank cards drawn in CSS, fanned and tilted, and the four things a customer
// can do with one. The cards are a picture of the product, so they are hidden from screen readers and
// the media block carries one description
@Component({
  selector: 'iv-card-fan',
  imports: [Brand],
  templateUrl: './card-fan.html',
  styleUrl: './card-fan.scss',
})
export class CardFan {
  // The fan is only a picture: the numbers are made up and masked like the real ones
  protected readonly cards: FanCard[] = [
    { tone: 'iron', lastFour: '4821', expiry: '09/29' },
    { tone: 'blue', lastFour: '7305', expiry: '03/30' },
    { tone: 'white', lastFour: '1196', expiry: '11/28' },
  ];
}
