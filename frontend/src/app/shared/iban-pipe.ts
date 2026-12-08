import { Pipe, PipeTransform } from '@angular/core';

// ISO 13616: two letters for the country, two check digits, then up to 30 letters or digits
const IBAN_SHAPE = /^[A-Z]{2}\d{2}[A-Z0-9]{1,30}$/;

// An IBAN as the API expects it, from one typed with spaces or in lower case
export function compactIban(value: string): string {
  return value.replace(/\s+/g, '').toUpperCase();
}

// Whether a typed value has the shape of an IBAN. Only the shape: ibanChecksumOk checks the digits
export function looksLikeIban(value: string): boolean {
  return IBAN_SHAPE.test(compactIban(value));
}

// The check digits of an IBAN (ISO 13616, MOD 97-10): the first four characters go to the end, every
// letter becomes two digits (A is 10, Z is 35), and the whole number must leave 1 when divided by 97.
// A single wrong or swapped character always breaks it, so a typo is caught before the API is asked.
// The number has up to 68 digits: the remainder is worked out digit by digit, as on paper
export function ibanChecksumOk(value: string): boolean {
  const compact = compactIban(value);
  if (!IBAN_SHAPE.test(compact)) {
    return false;
  }
  let remainder = 0;
  for (const char of compact.slice(4) + compact.slice(0, 4)) {
    const digits = char >= 'A' ? String(char.charCodeAt(0) - 55) : char;
    for (const digit of digits) {
      remainder = (remainder * 10 + Number(digit)) % 97;
    }
  }
  return remainder === 1;
}

// How many characters the IBANs of a country have. Only Spain's: the bank's accounts are Spanish,
// and for any other country the check waits until the field is left
const IBAN_LENGTHS: Readonly<Record<string, number>> = { ES: 24 };

// Whether every character of the IBAN is typed, so its check digits can be judged while typing
export function ibanComplete(value: string): boolean {
  const compact = compactIban(value);
  return compact.length === IBAN_LENGTHS[compact.slice(0, 2)];
}

// An IBAN as the field shows it while it is typed: letters and digits only, in capitals and in groups
// of four. A pasted "IBAN ES91 ..." loses its "IBAN", and dashes or line breaks of a copy go too
export function groupIban(text: string): string {
  return text
    .toUpperCase()
    .replace(/[^A-Z0-9]/g, '')
    .replace(/^IBAN/, '')
    .replace(/(.{4})(?=.)/g, '$1 ');
}

// A plain function, so code outside a template can format an IBAN without injecting the pipe.
// Anything that does not look like an IBAN comes back untouched rather than cut into odd groups.
export function formatIban(value: string): string {
  const compact = compactIban(value);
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
