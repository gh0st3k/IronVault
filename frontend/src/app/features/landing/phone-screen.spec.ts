import { TestBed } from '@angular/core/testing';
import { provideLanguage } from '../../core/i18n/provide-language';
import { PhoneScreen, SceneId } from './phone-screen';

describe('PhoneScreen', () => {
  async function open(scene: SceneId): Promise<HTMLElement> {
    const fixture = TestBed.createComponent(PhoneScreen);
    fixture.componentRef.setInput('scene', scene);
    await fixture.whenStable();
    return fixture.nativeElement;
  }

  const active = (page: HTMLElement) => page.querySelector('[role="tabpanel"].active');

  it('draws the phone: the time, the app bar and the account card on every screen', async () => {
    const page = await open('send');

    expect(page.querySelector('.clock')?.textContent).toBe('9:41');
    expect(page.querySelector('.app-bar iv-brand')?.getAttribute('aria-label')).toBe('IronVault');
    expect(page.querySelectorAll('.account')).toHaveLength(3);
    expect(active(page)?.querySelector('.account-type')?.textContent).toBe('Current account · EUR');
  });

  it('send: the recipient, the amount, the button and the confirmation', async () => {
    const page = await open('send');
    const panel = active(page);

    expect(panel?.querySelector('.to')?.textContent).toBe('To Carla Méndez');
    expect(panel?.querySelector('.iban')?.textContent).toBe('ES96 9999 0001 4300 0000 0005');
    expect(panel?.querySelector('.amount')?.textContent).toBe('€10.00');
    expect(panel?.querySelector('.send-button')?.textContent).toBe('Send');
    expect(panel?.querySelector('.strip')?.textContent).toContain('Sent: €10.00 to Carla');
    expect(page.querySelector('.bell-dot')).toBeNull();
  });

  it('get paid: two credits in green, the new balance and a dot on the bell', async () => {
    const page = await open('get-paid');
    const panel = active(page);

    expect(panel?.querySelector('.account-balance')?.textContent).toBe('€1,025.00');
    expect(Array.from(panel?.querySelectorAll('.rows li strong') ?? []).map((s) => s.textContent)).toEqual([
      'Bruno Costa sent you €15.00',
      'Carla Méndez sent you €10.00',
    ]);
    expect(Array.from(panel?.querySelectorAll('.iv-amount--credit') ?? []).map((c) => c.textContent)).toEqual([
      '+€15.00',
      '+€10.00',
    ]);
    expect(page.querySelector('.bell-dot')).not.toBeNull();
  });

  it('every month: the standing order with its next run and a Paid chip', async () => {
    const page = await open('every-month');
    const panel = active(page);

    expect(panel?.querySelector('.order-name')?.textContent).toBe('Gym');
    expect(panel?.textContent).toContain('€15.00, on the 9th of every month');
    expect(panel?.textContent).toContain('Next run 9 December 2026');
    expect(panel?.querySelector('.iv-status')?.textContent).toBe('Paid');
    expect(page.querySelector('.bell-dot')).toBeNull();
  });

  it('writes the amounts the way the language the app runs in does', async () => {
    TestBed.configureTestingModule({ providers: [provideLanguage('gl')] });
    const panel = active(await open('get-paid'));

    expect(panel?.querySelector('.account-balance')?.textContent).toBe('1.025,00\u00a0€');
    expect(
      Array.from(panel?.querySelectorAll('.iv-amount--credit') ?? []).map((c) => c.textContent),
    ).toEqual(['+15,00\u00a0€', '+10,00\u00a0€']);
  });
});
