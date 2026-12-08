import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { LandingHeader } from './landing-header';

describe('LandingHeader', () => {
  async function open(inputs: { wide: boolean }): Promise<HTMLElement> {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    const fixture = TestBed.createComponent(LandingHeader);
    fixture.componentRef.setInput('wide', inputs.wide);
    await fixture.whenStable();
    return fixture.nativeElement;
  }

  function link(page: HTMLElement, text: string): string | null | undefined {
    return Array.from(page.querySelectorAll('a'))
      .find((a) => a.textContent?.trim() === text)
      ?.getAttribute('href');
  }

  // The QR card belongs to the hero, under the bar: the bar holds only the name and the links
  it('on a wide screen links the sections and the way in, with no QR card', async () => {
    const page = await open({ wide: true });

    expect(link(page, 'Accounts')).toBe('#accounts');
    expect(link(page, 'Cards')).toBe('#cards');
    expect(link(page, 'Security')).toBe('#security');
    expect(link(page, 'For developers')).toBe('#developers');
    expect(link(page, 'Log in')).toBe('/login');
    expect(link(page, 'Register')).toBe('/register');
    expect(page.querySelector('.qr-card')).toBeNull();
  });

  it('offers the language picker next to the way in, outside its navigation', async () => {
    const page = await open({ wide: true });

    expect(page.querySelector('.end iv-language-picker + nav.way-in')).not.toBeNull();
    expect(page.querySelector('nav iv-language-picker')).toBeNull();
  });

  // A phone has no room for the pill beside the picker and a translated Log in; the hero right under the
  // bar has its own way to register
  it('on a phone shows the language picker and Log in, with no sections, pill or QR', async () => {
    const page = await open({ wide: false });

    expect(page.querySelector('iv-language-picker')).not.toBeNull();
    expect(link(page, 'Log in')).toBe('/login');
    expect(link(page, 'Register')).toBeUndefined();
    expect(page.querySelector('.sections')).toBeNull();
    expect(page.querySelector('.qr-card')).toBeNull();
  });
});
