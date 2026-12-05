import { formatMoney } from './money';

describe('formatMoney', () => {
  it.each([
    [1234.5, 'EUR', '€1,234.50'],
    [80, 'GBP', '£80.00'],
    [0.1, 'USD', '$0.10'],
  ])('writes %s %s as %s, like the currency pipe', (amount, currency, text) => {
    expect(formatMoney(amount, currency, 'en-US')).toBe(text);
  });
});
