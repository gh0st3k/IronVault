import { TestBed } from '@angular/core/testing';
import { PhoneBar } from './phone-bar';

describe('PhoneBar', () => {
  async function open(alert: boolean): Promise<HTMLElement> {
    const fixture = TestBed.createComponent(PhoneBar);
    fixture.componentRef.setInput('alert', alert);
    await fixture.whenStable();
    return fixture.nativeElement;
  }

  it('shows the time, the wordmark and the bell, hidden from screen readers', async () => {
    const page = await open(false);

    expect(page.querySelector('.clock')?.textContent).toBe('9:41');
    expect(page.textContent).toContain('IronVault');
    expect(page.querySelector('.bell')).not.toBeNull();
    expect(page.querySelector('.top')?.getAttribute('aria-hidden')).toBe('true');
  });

  it('puts a brass dot on the bell only when something new arrived', async () => {
    expect((await open(true)).querySelector('.bell-dot')).not.toBeNull();
    expect((await open(false)).querySelector('.bell-dot')).toBeNull();
  });
});
