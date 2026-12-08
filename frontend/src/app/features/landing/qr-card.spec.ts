import { TestBed } from '@angular/core/testing';
import { QrCard } from './qr-card';

describe('QrCard', () => {
  async function open(qr: string): Promise<HTMLElement> {
    const fixture = TestBed.createComponent(QrCard);
    fixture.componentRef.setInput('qr', qr);
    await fixture.whenStable();
    return fixture.nativeElement;
  }

  it('shows the code with what it is for under it', async () => {
    const card = await open('data:image/svg+xml;base64,AAAA');
    const code = card.querySelector<HTMLImageElement>('figure.qr-card img');

    expect(code?.getAttribute('src')).toBe('data:image/svg+xml;base64,AAAA');
    expect(code?.alt).toBe('QR code to open IronVault on your phone');
    expect(card.querySelector('figcaption')?.textContent).toBe('Scan to try it on your phone');
  });

  it('keeps the place of the code while it is being drawn', async () => {
    const card = await open('');

    expect(card.querySelector('img')).toBeNull();
    expect(card.querySelector('.qr-wait')?.getAttribute('aria-hidden')).toBe('true');
  });
});
