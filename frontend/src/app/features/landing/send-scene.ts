import { Component, ElementRef, signal, viewChildren } from '@angular/core';
import { RouterLink } from '@angular/router';
import { IbanPipe } from '../../shared/iban-pipe';

type SceneId = 'send' | 'get-paid' | 'every-month';

interface Scene {
  id: SceneId;
  label: string;
}

// The iron section after the hero: what the app does, shown on a phone whose screen is real markup.
// The three tabs follow the WAI-ARIA tabs pattern: one tab in the tab order, the arrow keys move
// between the tabs and select the one they land on
@Component({
  selector: 'iv-send-scene',
  imports: [IbanPipe, RouterLink],
  templateUrl: './send-scene.html',
  styleUrl: './send-scene.scss',
})
export class SendScene {
  protected readonly scenes: Scene[] = [
    { id: 'send', label: 'Send' },
    { id: 'get-paid', label: 'Get paid' },
    { id: 'every-month', label: 'Every month' },
  ];
  protected readonly selected = signal<SceneId>('send');

  // The IBAN as the API keeps it; the pipe prints it in groups of four
  protected readonly carlaIban = 'ES9699990001430000000005';

  private readonly tabButtons = viewChildren<ElementRef<HTMLButtonElement>>('tab');

  protected select(id: SceneId): void {
    this.selected.set(id);
  }

  protected move(event: KeyboardEvent, from: number): void {
    const last = this.scenes.length - 1;
    const target = {
      ArrowRight: from === last ? 0 : from + 1,
      ArrowLeft: from === 0 ? last : from - 1,
      Home: 0,
      End: last,
    }[event.key];
    if (target === undefined) {
      return;
    }
    event.preventDefault();
    this.select(this.scenes[target].id);
    this.tabButtons()[target].nativeElement.focus();
  }
}
