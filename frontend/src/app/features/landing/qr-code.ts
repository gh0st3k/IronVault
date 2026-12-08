import type { BitMatrix } from 'qrcode';

// Modules of light ground around the code
const MARGIN = 1;

// The vault wheel of the wordmark (shared/brand.ts) on its 24 by 24 grid, in fills only, so it takes the
// black of the modules: the rim, the cross of the spokes and the hub
const WHEEL =
  '<path fill-rule="evenodd" d="M0 12a12 12 0 1 0 24 0a12 12 0 1 0-24 0ZM4.5 12a7.5 7.5 0 1 0 15 0a7.5 7.5 0 1 0-15 0Z"/>' +
  '<path d="M11 4h2v16h-2ZM4 11h16v2H4Z"/>' +
  '<circle cx="12" cy="12" r="2.5"/>';

// The QR code of a text, with the vault wheel in its middle, as an SVG data URL. It uses the highest error
// correction (H), which rebuilds up to 30% of a code: the modules given up to the wheel are far fewer
export async function drawQrCode(text: string): Promise<string> {
  // qrcode is CommonJS: the production build hands it over only as the default export, the development
  // server also by name, so the functions are taken from default when there is one
  const module = await import('qrcode');
  const qrcode = module.default ?? module;
  const code = qrcode.create(text, { errorCorrectionLevel: 'H' });
  return `data:image/svg+xml;base64,${btoa(qrSvg(code.modules))}`;
}

// The dark modules as black squares, except in a clear square in the middle, about a quarter of the code
// wide, where the wheel goes with one module of ground around it. The light ground is the card's white
export function qrSvg(modules: BitMatrix): string {
  const size = modules.size;
  // An odd number of modules: the code's size is odd too, so the square sits on the grid, centred
  const clear = 2 * Math.round((size / 4 - 1) / 2) + 1;
  const start = (size - clear) / 2;
  const inClear = (i: number) => i >= start && i < start + clear;

  let squares = '';
  for (let row = 0; row < size; row++) {
    for (let col = 0; col < size; col++) {
      if (modules.get(row, col) && !(inClear(row) && inClear(col))) {
        squares += `M${col + MARGIN} ${row + MARGIN}h1v1h-1Z`;
      }
    }
  }

  const side = size + 2 * MARGIN;
  const wheelAt = start + MARGIN + 1;
  const wheelScale = (clear - 2) / 24;
  return (
    `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${side} ${side}">` +
    `<path shape-rendering="crispEdges" d="${squares}"/>` +
    `<g transform="translate(${wheelAt} ${wheelAt}) scale(${wheelScale})">${WHEEL}</g>` +
    '</svg>'
  );
}
