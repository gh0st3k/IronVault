import { HttpErrorResponse } from '@angular/common/http';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { form } from '@angular/forms/signals';
import { fieldErrorsOf } from './field-errors';

describe('fieldErrorsOf', () => {
  // form() needs an injection context, as in a component
  function orderForm() {
    return TestBed.runInInjectionContext(() => form(signal({ toIban: '', amount: '' })));
  }

  function refused(errors: Record<string, string>): HttpErrorResponse {
    return new HttpErrorResponse({
      status: 400,
      error: { title: 'Bad Request', status: 400, detail: 'Some fields are not valid', errors },
    });
  }

  it('puts each refused field of the API under the field of the form with its name', () => {
    const fields = orderForm();

    const errors = fieldErrorsOf(refused({ amount: 'Amount must be positive' }), {
      toIban: fields.toIban,
      amount: fields.amount,
    });

    expect(errors).toEqual([
      { kind: 'server', message: 'Amount must be positive', fieldTree: fields.amount },
    ]);
  });

  it('leaves out the fields the form does not show, and names inherited from objects', () => {
    const fields = orderForm();

    const errors = fieldErrorsOf(refused({ dayOfMonth: 'Too late', toString: 'Not a field' }), {
      amount: fields.amount,
    });

    expect(errors).toEqual([]);
  });

  it('finds nothing in an answer that is not a problem', () => {
    expect(fieldErrorsOf(new Error('offline'), {})).toEqual([]);
  });
});
