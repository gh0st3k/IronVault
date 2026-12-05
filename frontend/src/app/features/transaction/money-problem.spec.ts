import { HttpErrorResponse } from '@angular/common/http';
import { moneyProblem } from './money-problem';

const NOT_ENOUGH = new HttpErrorResponse({
  status: 422,
  error: {
    title: 'Insufficient funds',
    status: 422,
    detail: 'Account ES8099990001450000000001 does not have enough money for this movement',
    balance: 70,
  },
});

describe('moneyProblem', () => {
  it('adds the balance the problem carries, in the currency of the account', () => {
    expect(moneyProblem(NOT_ENOUGH, 'EUR', 'en-US')).toBe(
      'Account ES8099990001450000000001 does not have enough money for this movement. ' +
        'Balance: €70.00.',
    );
  });

  it('gives only the detail when the currency is not known', () => {
    expect(moneyProblem(NOT_ENOUGH, '', 'en-US')).toBe(
      'Account ES8099990001450000000001 does not have enough money for this movement',
    );
  });
});
