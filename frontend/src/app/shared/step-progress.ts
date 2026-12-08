import { Component, computed, input } from '@angular/core';

// Where a form of several steps is: "Step 2 of 5" over a bar with one segment per step, the done
// ones and the current one in black. The words are for everyone; the bar only repeats them, so a
// screen reader skips it
@Component({
  selector: 'iv-step-progress',
  template: `
    <p class="count" i18n="@@steps.count">Step {{ current() }} of {{ total() }}</p>
    <div class="bar" aria-hidden="true">
      @for (segment of segments(); track $index) {
        <span class="segment" [class.reached]="segment"></span>
      }
    </div>
  `,
  styles: `
    :host {
      display: block;
    }

    .count {
      margin: 0 0 var(--iv-space-2);
      color: var(--iv-color-slate);
      font-size: var(--iv-font-size-sm);
      font-weight: var(--iv-font-weight-medium);
    }

    .bar {
      display: flex;
      gap: var(--iv-space-1);
    }

    .segment {
      flex: 1;
      block-size: var(--iv-space-1);
      border-radius: var(--iv-radius-pill);
      background: var(--iv-color-hairline);
      transition: background-color var(--iv-motion-duration) ease-out;
    }

    .reached {
      background: var(--iv-color-iron);
    }
  `,
})
export class StepProgress {
  // The current step, counted from 1
  readonly current = input.required<number>();
  readonly total = input.required<number>();

  protected readonly segments = computed(() =>
    Array.from({ length: this.total() }, (_, index) => index < this.current()),
  );
}
