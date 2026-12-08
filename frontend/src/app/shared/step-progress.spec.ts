import { TestBed } from '@angular/core/testing';
import { StepProgress } from './step-progress';

describe('StepProgress', () => {
  async function render(current: number, total: number) {
    const fixture = TestBed.createComponent(StepProgress);
    fixture.componentRef.setInput('current', current);
    fixture.componentRef.setInput('total', total);
    await fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  it('says in words which step this is', async () => {
    const page = await render(2, 5);

    expect(page.querySelector('.count')?.textContent?.trim()).toBe('Step 2 of 5');
  });

  it('fills one segment of the bar for every step reached, and hides the bar from screen readers', async () => {
    const page = await render(2, 5);

    const segments = [...page.querySelectorAll('.segment')];
    expect(segments.map((segment) => segment.classList.contains('reached'))).toEqual([
      true,
      true,
      false,
      false,
      false,
    ]);
    expect(page.querySelector('.bar')?.getAttribute('aria-hidden')).toBe('true');
  });
});
