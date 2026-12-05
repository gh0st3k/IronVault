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

  it.each(['10.005', '1234.567', '1.2345'])('refuses %s: more than two decimals, as the API does', (text) => {
    expect(amountProblem(text)).toBe('Use at most 2 decimals.');
  });

  it.each(['1,000', '12,345,678', '1,000.50', '1.000,50'])(
    'says that %s has thousands separators the API does not take',
    (text) => {
      expect(amountProblem(text)).toBe(
        'Leave out thousands separators and use at most 2 decimals, such as 1000.50.',
      );
    },
  );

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
