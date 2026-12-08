import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { LandingHeader } from './landing-header';

describe('LandingHeader', () => {
  async function open(inputs: { wide: boolean; qr?: string }): Promise<HTMLElement> {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    const fixture = TestBed.createComponent(LandingHeader);
    fixture.componentRef.setInput('wide', inputs.wide);
    fixture.componentRef.setInput('qr', inputs.qr ?? '');
    await fixture.whenStable();
    return fixture.nativeElement;
  }

  function link(page: HTMLElement, text: string): string | null | undefined {
    return Array.from(page.querySelectorAll('a'))
      .find((a) => a.textContent?.trim() === text)
      ?.getAttribute('href');
  }

  it('on a wide screen links the sections and shows the QR card', async () => {
    const page = await open({ wide: true, qr: 'data:image/png;base64,AAAA' });

    expect(link(page, 'Accounts')).toBe('#accounts');
    expect(link(page, 'Cards')).toBe('#cards');
    expect(link(page, 'Security')).toBe('#security');
    expect(link(page, 'For developers')).toBe('#developers');
    expect(link(page, 'Log in')).toBe('/login');
    expect(page.querySelector('.qr-card')?.textContent).toContain('Try it on your phone');
    expect(page.querySelector('.qr-card img')?.getAttribute('src')).toBe('data:image/png;base64,AAAA');
    expect(link(page, 'Register')).toBeUndefined();
  });

  it('on a phone shows Log in and a Register pill, with no sections and no QR', async () => {
    const page = await open({ wide: false });

    expect(link(page, 'Log in')).toBe('/login');
    expect(link(page, 'Register')).toBe('/register');
    expect(page.querySelector('.sections')).toBeNull();
    expect(page.querySelector('.qr-card')).toBeNull();
  });
});
