import { Component } from '@angular/core';
import { Brand } from '../../shared/brand';

// The foot of the page: the name, the sections, the developer links and what the project is
@Component({
  selector: 'iv-landing-footer',
  imports: [Brand],
  templateUrl: './landing-footer.html',
  styleUrl: './landing-footer.scss',
})
export class LandingFooter {}
