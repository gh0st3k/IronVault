import { PathKind, required, SchemaPath, SchemaPathRules, validate } from '@angular/forms/signals';

// An amount as people type it: digits, then a point or a comma and one or two decimals. At most 13
// digits before the point keeps the number exact once it travels as JSON; the API allows more, but no
// one moves ten trillion through this app
const AMOUNT = /^\d{1,13}([.,]\d{1,2})?$/;
const TOO_MANY_DECIMALS = /^\d+[.,]\d{3,}$/;
// Thousands written with separators: 1,000 or 1,000.50 in English, 1.000,50 in Spanish. 10.005 is left
// out on purpose: with a point it reads as three decimals
const THOUSANDS = /^\d{1,3}(,\d{3})+(\.\d{1,2})?$|^\d{1,3}(\.\d{3})+,\d{1,2}$/;

// What is wrong with a typed amount, in words for the field, or undefined when it can be sent.
// An empty amount is left to the required rule, so the field shows one message at a time; that rule
// lets spaces through, so an amount of only spaces is refused here
export function amountProblem(text: string): string | undefined {
  const value = text.trim();
  if (value === '') {
    return text === '' ? undefined : $localize`:@@amount.required:Enter an amount.`;
  }
  if (THOUSANDS.test(value)) {
    return $localize`:@@amount.thousands:Leave out thousands separators and use at most 2 decimals, such as 1000.50.`;
  }
  if (TOO_MANY_DECIMALS.test(value)) {
    return $localize`:@@amount.decimals:Use at most 2 decimals.`;
  }
  if (!AMOUNT.test(value)) {
    return $localize`:@@amount.format:Enter an amount such as 25.50.`;
  }
  if (toAmount(value) <= 0) {
    return $localize`:@@amount.positive:The amount must be greater than zero.`;
  }
  return undefined;
}

// The amount to send, from text that amountProblem accepted. The browser only converts it: every
// balance is computed by the API
export function toAmount(text: string): number {
  return Number(text.trim().replace(',', '.'));
}

// The rules of an amount field in a signal form: filled in, at most 2 decimals and more than zero,
// like the API's own checks, so a wrong amount never leaves the browser
export function amountRules<TPathKind extends PathKind>(
  path: SchemaPath<string, SchemaPathRules.Supported, TPathKind>,
): void {
  required(path, { message: $localize`:@@amount.required:Enter an amount.` });
  validate(path, ({ value }) => {
    const message = amountProblem(value());
    return message ? { kind: 'amount', message } : undefined;
  });
}
