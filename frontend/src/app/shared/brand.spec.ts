import { TestBed } from '@angular/core/testing';
import { Brand } from './brand';

describe('Brand', () => {
  async function render(): Promise<HTMLElement> {
    const fixture = TestBed.createComponent(Brand);
    await fixture.whenStable();
    return fixture.nativeElement;
  }

  it('is named IronVault for assistive technology, as one image', async () => {
    const mark = await render();

    expect(mark.getAttribute('role')).toBe('img');
    expect(mark.getAttribute('aria-label')).toBe('IronVault');
  });

  it('spells IRON VAULT in capitals, two words, with the wheel as the O, hidden from screen readers', async () => {
    const mark = await render();
    const wheel = mark.querySelector('svg.wheel');

    expect(wheel?.previousSibling?.textContent).toBe('IR');
    expect(wheel?.nextSibling?.textContent).toBe('N VAULT');
    expect(wheel?.getAttribute('aria-hidden')).toBe('true');
  });
});
