import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { SendScene } from './send-scene';

describe('SendScene', () => {
  let fixture: ComponentFixture<SendScene>;
  let page: HTMLElement;

  beforeEach(async () => {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    fixture = TestBed.createComponent(SendScene);
    await fixture.whenStable();
    page = fixture.nativeElement;
  });

  const tabs = () => Array.from(page.querySelectorAll<HTMLButtonElement>('[role="tab"]'));
  const activePanel = () => page.querySelector('[role="tabpanel"].active')?.textContent ?? '';

  async function press(tab: HTMLElement, key: string): Promise<void> {
    tab.dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true }));
    await fixture.whenStable();
  }

  it('is a tab list with three tabs, the first selected, linked to their panels', () => {
    expect(page.querySelector('[role="tablist"]')).not.toBeNull();
    expect(tabs().map((t) => t.textContent?.trim())).toEqual(['Send', 'Get paid', 'Every month']);
    expect(tabs().map((t) => t.getAttribute('aria-selected'))).toEqual(['true', 'false', 'false']);
    expect(tabs().map((t) => t.getAttribute('tabindex'))).toEqual(['0', '-1', '-1']);
    for (const tab of tabs()) {
      const panel = page.querySelector(`#${tab.getAttribute('aria-controls')}`);
      expect(panel?.getAttribute('aria-labelledby')).toBe(tab.id);
    }
  });

  it('shows the transfer on the first tab, with the IBAN in groups of four', () => {
    expect(activePanel()).toContain('To Carla Méndez');
    expect(activePanel()).toContain('ES96 9999 0001 4300 0000 0005');
    expect(activePanel()).toContain('€10.00');
    expect(activePanel()).toContain('Sent: €10.00 to Carla');
  });

  it('changes the screen when a tab is clicked', async () => {
    tabs()[1].click();
    await fixture.whenStable();

    expect(tabs()[1].getAttribute('aria-selected')).toBe('true');
    expect(activePanel()).toContain('€1,025.00');
    expect(activePanel()).toContain('Bruno Costa sent you €15.00');
    expect(activePanel()).toContain('Carla Méndez sent you €10.00');

    tabs()[2].click();
    await fixture.whenStable();

    expect(activePanel()).toContain('on the 9th of every month');
    expect(activePanel()).toContain('Paid');
  });

  it('moves between the tabs with the arrow keys, wrapping at both ends', async () => {
    await press(tabs()[0], 'ArrowRight');
    expect(tabs()[1].getAttribute('aria-selected')).toBe('true');
    expect(document.activeElement).toBe(tabs()[1]);

    await press(tabs()[1], 'ArrowLeft');
    await press(tabs()[0], 'ArrowLeft');
    expect(tabs()[2].getAttribute('aria-selected')).toBe('true');

    await press(tabs()[2], 'Home');
    expect(tabs()[0].getAttribute('aria-selected')).toBe('true');
    await press(tabs()[0], 'End');
    expect(tabs()[2].getAttribute('aria-selected')).toBe('true');
  });

  it('ignores the other keys', async () => {
    await press(tabs()[0], 'a');

    expect(tabs()[0].getAttribute('aria-selected')).toBe('true');
  });

  it('hides the panels that are not selected from the keyboard and from screen readers', () => {
    const panels = Array.from(page.querySelectorAll('[role="tabpanel"]'));

    expect(panels.map((p) => p.hasAttribute('inert'))).toEqual([false, true, true]);
  });
});
