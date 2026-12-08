import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Landing } from './landing';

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

  function link(page: HTMLElement, text: string, within = 'body'): string | null | undefined {
    const anchors = Array.from(page.querySelectorAll(`${within} a`));
    return anchors.find((a) => a.textContent?.trim() === text)?.getAttribute('href');
  }

  it('says what IronVault is and how to start', async () => {
    const page = await open(wide);

    expect(page.querySelector('h1')?.textContent).toBe('Money that holds its ground.');
    expect(page.querySelectorAll('.tile')).toHaveLength(3);
    expect(page.querySelector('footer')?.textContent).toContain('The money is not real.');
  });

  it('links Log in and Register in the header, and the main button to Register', async () => {
    const page = await open(wide);

    expect(link(page, 'Log in', '.bar')).toBe('/login');
    expect(link(page, 'Register', '.bar')).toBe('/register');
    expect(link(page, 'Get €1,000 to start')).toBe('/register');
    expect(link(page, 'Log in', '.cta')).toBe('/login');
  });

  it('draws the QR code of the address of the page', async () => {
    const page = await open(wide);
    const qr = page.querySelector<HTMLImageElement>('.qr-card img');

    expect(qr?.getAttribute('src')).toMatch(/^data:image\/png;base64,/);
    expect(qr?.alt).toBe('QR code to open IronVault on your phone');
    expect(page.querySelector('.qr-card')?.textContent).toContain('Scan to try it on your phone');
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

  it('shows only the poster, and no QR code, on a narrow screen', async () => {
    const page = await open({ wide: false, reducedMotion: false });

    expect(page.querySelector('video')).toBeNull();
    expect(page.querySelector('img.backdrop')?.getAttribute('src')).toBe('landing/hero.jpg');
    expect(page.querySelector('.qr-card')).toBeNull();
  });
});
