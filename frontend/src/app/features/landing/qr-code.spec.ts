import { create } from 'qrcode';
import { drawQrCode, qrSvg } from './qr-code';

// The top left corner of every module the SVG draws, as "x y"
function drawn(svg: string): Set<string> {
  return new Set(Array.from(svg.matchAll(/M(\d+) (\d+)h1v1h-1Z/g), (m) => `${m[1]} ${m[2]}`));
}

describe('qrSvg', () => {
  // 25 characters: version 4 at the highest correction, 33 modules a side
  const code = create('https://ironvault.example', { errorCorrectionLevel: 'H' });
  const svg = qrSvg(code.modules);

  it('draws the code with one module of ground around it', () => {
    expect(code.modules.size).toBe(33);
    expect(svg).toContain('viewBox="0 0 35 35"');
  });

  it('leaves a square of nine modules clear in the middle and draws every other dark module', () => {
    const squares = drawn(svg);
    // Modules 12 to 20 of 0 to 32 are the middle nine; the SVG shifts everything by the margin
    const middle = (i: number) => i >= 12 && i <= 20;
    for (let row = 0; row < 33; row++) {
      for (let col = 0; col < 33; col++) {
        const shown = Boolean(code.modules.get(row, col)) && !(middle(row) && middle(col));
        expect(squares.has(`${col + 1} ${row + 1}`)).toBe(shown);
      }
    }
  });

  it('puts the wheel in the clear square, one module in from its edges', () => {
    expect(svg).toMatch(/<g transform="translate\(14 14\) scale\(0\.2916+7?\)">/);
    expect(svg).toContain('<circle cx="12" cy="12" r="2.5"/>');
  });
});

describe('drawQrCode', () => {
  it('draws an SVG image of the text at the highest error correction, which survives the wheel', async () => {
    const text = 'https://ironvault.example';
    const url = await drawQrCode(text);
    const high = create(text, { errorCorrectionLevel: 'H' }).modules.size + 2;

    expect(url).toMatch(/^data:image\/svg\+xml;base64,/);
    expect(atob(url.split(',')[1])).toContain(`viewBox="0 0 ${high} ${high}"`);
    // The default level makes a smaller code of the same text, so the size tells the level apart
    expect(create(text).modules.size + 2).toBeLessThan(high);
  });
});
