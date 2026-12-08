import { Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';

// The first screen: the video full bleed, the headline and the way in at the bottom left. The poster is
// always there; the video is laid over it only when the page decided it may play
@Component({
  selector: 'iv-landing-hero',
  imports: [RouterLink],
  templateUrl: './landing-hero.html',
  styleUrl: './landing-hero.scss',
})
export class LandingHero {
  readonly video = input(false);
}
