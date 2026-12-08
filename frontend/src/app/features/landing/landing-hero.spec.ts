import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { LandingHero } from './landing-hero';

describe('LandingHero', () => {
  async function open(video: boolean, wide = false, qr = ''): Promise<HTMLElement> {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    const fixture = TestBed.createComponent(LandingHero);
    fixture.componentRef.setInput('video', video);
    fixture.componentRef.setInput('wide', wide);
    fixture.componentRef.setInput('qr', qr);
    await fixture.whenStable();
    return fixture.nativeElement;
  }

  it('says the headline and links the way in', async () => {
    const page = await open(true);
    const hrefs = (text: string) =>
      Array.from(page.querySelectorAll('a'))
        .find((a) => a.textContent?.trim() === text)
        ?.getAttribute('href');

    expect(page.querySelector('h1')?.textContent?.replace(/\s+/g, ' ').trim()).toBe(
      'Every euro, accounted for.',
    );
    expect(hrefs('Get €1,000 to start')).toBe('/register');
    expect(hrefs('Log in')).toBe('/login');
  });

  it('plays the video over the poster when it may play', async () => {
    const page = await open(true);

    expect(page.querySelector('video source')?.getAttribute('src')).toBe('landing/hero.mp4');
    expect(page.querySelector('img.backdrop')?.getAttribute('src')).toBe('landing/hero.jpg');
  });

  it('shows only the poster when the video may not play', async () => {
    const page = await open(false);

    expect(page.querySelector('video')).toBeNull();
    expect(page.querySelector('img.backdrop')?.getAttribute('src')).toBe('landing/hero.jpg');
  });

  it('offers the QR card beside the way in on a wide screen', async () => {
    const page = await open(true, true, 'data:image/svg+xml;base64,AAAA');

    expect(page.querySelector('.foot > iv-qr-card img')?.getAttribute('src')).toBe(
      'data:image/svg+xml;base64,AAAA',
    );
  });

  it('has no QR card on a phone', async () => {
    const page = await open(false, false);

    expect(page.querySelector('iv-qr-card')).toBeNull();
  });
});
