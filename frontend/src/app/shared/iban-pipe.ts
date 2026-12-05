import { Pipe, PipeTransform } from '@angular/core';

// ISO 13616: two letters for the country, two check digits, then up to 30 letters or digits
const IBAN_SHAPE = /^[A-Z]{2}\d{2}[A-Z0-9]{1,30}$/;

// A plain function, so code outside a template can format an IBAN without injecting the pipe.
// Anything that does not look like an IBAN comes back untouched rather than cut into odd groups.
export function formatIban(value: string): string {
  const compact = value.replace(/\s+/g, '').toUpperCase();
  if (!IBAN_SHAPE.test(compact)) {
    return value;
  }
  return compact.replace(/(.{4})(?=.)/g, '$1 ');
}

// {{ account.iban | iban }} prints ES91 2100 0418 4502 0005 1332, the way banks print it on paper
@Pipe({ name: 'iban' })
export class IbanPipe implements PipeTransform {
  transform(value: string | null | undefined): string | null | undefined {
    return value ? formatIban(value) : value;
  }
}
