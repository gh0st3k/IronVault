import { ReadonlyFieldTree, ValidationError } from '@angular/forms/signals';
import { problemOf } from '../core/problem-detail';

// A 400 of the API names each refused field with its name in the request body. Returned from a form's
// submit action, the ones the form shows go under their fields until the value changes; the rest are
// left to the message on top
export function fieldErrorsOf(
  error: unknown,
  fields: Readonly<Record<string, ReadonlyFieldTree<unknown>>>,
): ValidationError.WithOptionalFieldTree[] {
  return Object.entries(problemOf(error)?.errors ?? {})
    .filter(([name]) => Object.hasOwn(fields, name))
    .map(([name, message]) => ({ kind: 'server', message, fieldTree: fields[name] }));
}
