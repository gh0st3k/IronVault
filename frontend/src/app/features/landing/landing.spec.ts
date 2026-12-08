import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Landing } from './landing';
import { drawQrCode } from './qr-code';

// jsdom has no matchMedia: each test says which screen the visitor has
function stubScreen(screen: { wide: boolean; reducedMotion: boolean }): void {
  vi.stubGlobal('matchMedia', (query: string) => ({
    matches: query.includes('prefers-reduced-motion') ? screen.reducedMotion : screen.wide,
    addEventListener: () => undefined,
    removeEventListener: () => undefined,
  }));
}

describe('Landing', () => {
  afterEach(() => vi.unstubAllGlobals());

  async function open(screen: { wide: boolean; reducedMotion: boolean }): Promise<HTMLElement> {
    stubScreen(screen);
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    const fixture = TestBed.createComponent(Landing);
    await fixture.whenStable();
    // The QR code is drawn after its library loads
    await vi.waitFor(() => {
      if (screen.wide) {
        fixture.detectChanges();
        expect(fixture.nativeElement.querySelector('.qr-card img')).not.toBeNull();
      }
    });
    return fixture.nativeElement;
  }

  const wide = { wide: true, reducedMotion: false };

  it('says what IronVault is and how to start', async () => {
    const page = await open(wide);

    expect(page.querySelector('h1')?.textContent?.replace(/\s+/g, ' ').trim()).toBe(
      'Every euro, accounted for.',
    );
    expect(Array.from(page.querySelectorAll('main h2')).map((h) => h.textContent)).toEqual([
      'Send money in seconds',
      'Cards you control',
      'Every movement on record',
      'Built like a real bank',
      'Safe by design',
      'Get €1,000 to start.',
    ]);
    expect(page.querySelector('footer')?.textContent).toContain('The money is not real.');
  });

  it('has a section for every anchor of the header', async () => {
    const page = await open(wide);
    const anchors = Array.from(page.querySelectorAll('header a[href^="#"]')).map((a) =>
      a.getAttribute('href')?.slice(1),
    );

    expect(anchors).toEqual(['accounts', 'cards', 'security', 'developers']);
    for (const id of anchors) {
      expect(page.querySelector(`main #${id}`)).not.toBeNull();
    }
  });

  it('draws the QR code of the address of the page once and shows it twice', async () => {
    const page = await open(wide);
    const codes = Array.from(page.querySelectorAll<HTMLImageElement>('.qr-card img'));

    expect(codes).toHaveLength(2);
    expect(codes[0].getAttribute('src')).toBe(await drawQrCode(document.location.origin));
    expect(codes[1].getAttribute('src')).toBe(codes[0].getAttribute('src'));
    expect(codes[0].alt).toBe('QR code to open IronVault on your phone');
  });

  it('plays the video on a wide screen with normal motion', async () => {
    const page = await open(wide);

    expect(page.querySelector('video source')?.getAttribute('src')).toBe('landing/hero.mp4');
  });

  it('shows only the poster when the visitor asked for reduced motion', async () => {
    const page = await open({ wide: true, reducedMotion: true });

    expect(page.querySelector('video')).toBeNull();
    expect(page.querySelector('img.backdrop')?.getAttribute('src')).toBe('landing/hero.jpg');
  });

  it('shows only the poster, no QR code and a Register pill on a narrow screen', async () => {
    const page = await open({ wide: false, reducedMotion: false });

    expect(page.querySelector('video')).toBeNull();
    expect(page.querySelector('img.backdrop')?.getAttribute('src')).toBe('landing/hero.jpg');
    expect(page.querySelector('.qr-card')).toBeNull();
    expect(
      Array.from(page.querySelectorAll('header a')).some((a) => a.textContent?.trim() === 'Register'),
    ).toBe(true);
  });
});
