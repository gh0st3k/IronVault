import { amountProblem, toAmount } from './amount';

describe('amountProblem', () => {
  it.each(['25', '25.5', '25.50', '0.01', '1234567890123.99', '25,50', ' 25.50 '])(
    'accepts %s',
    (text) => {
      expect(amountProblem(text)).toBeUndefined();
    },
  );

  it('leaves an empty amount to the required rule', () => {
    expect(amountProblem('')).toBeUndefined();
  });

  it('refuses an amount of only spaces, which the required rule lets through', () => {
    expect(amountProblem('   ')).toBe('Enter an amount.');
  });

  it('refuses more than two decimals, as the API does', () => {
    expect(amountProblem('10.005')).toBe('Use at most 2 decimals.');
  });

  it.each(['0', '0.00', '0,0'])('refuses %s, which is not more than zero', (text) => {
    expect(amountProblem(text)).toBe('The amount must be greater than zero.');
  });

  it.each(['-5', 'ten', '1e3', '12.', '.5', '12345678901234'])('refuses %s', (text) => {
    expect(amountProblem(text)).toBe('Enter an amount such as 25.50.');
  });
});

describe('toAmount', () => {
  it.each([
    ['25', 25],
    ['25.50', 25.5],
    ['25,50', 25.5],
    [' 1234567890123.99 ', 1234567890123.99],
  ])('turns %s into %s', (text, amount) => {
    expect(toAmount(text)).toBe(amount);
  });
});
