import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { LandingClosing } from './landing-closing';

describe('LandingClosing', () => {
  async function open(wide: boolean, qr = ''): Promise<HTMLElement> {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    const fixture = TestBed.createComponent(LandingClosing);
    fixture.componentRef.setInput('wide', wide);
    fixture.componentRef.setInput('qr', qr);
    await fixture.whenStable();
    return fixture.nativeElement;
  }

  it('repeats the offer with a Register pill', async () => {
    const page = await open(false);

    expect(page.querySelector('h2')?.textContent).toBe('Get €1,000 to start.');
    expect(page.querySelector('a')?.getAttribute('href')).toBe('/register');
    expect(page.querySelector('a')?.textContent?.trim()).toBe('Register');
  });

  it('shows the QR card on a wide screen', async () => {
    const page = await open(true, 'data:image/png;base64,AAAA');

    expect(page.querySelector('.qr-card img')?.getAttribute('src')).toBe('data:image/png;base64,AAAA');
    expect(page.querySelector('.qr-card')?.textContent).toContain('Scan to try it on your phone');
  });

  it('has no QR card on a phone', async () => {
    const page = await open(false);

    expect(page.querySelector('.qr-card')).toBeNull();
  });
});
