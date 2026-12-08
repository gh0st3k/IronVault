import { CurrencyPipe } from '@angular/common';
import { Component } from '@angular/core';

// "Every movement on record": text on the left and a monthly statement drawn in markup on the right. The
// figures add up: 2,480.00 + 1,115.50 - 875.30 = 2,720.20, and the currency pipe writes them the way the
// language of the app does
@Component({
  selector: 'iv-statement-sheet',
  imports: [CurrencyPipe],
  templateUrl: './statement-sheet.html',
  styleUrl: './statement-sheet.scss',
})
export class StatementSheet {}
