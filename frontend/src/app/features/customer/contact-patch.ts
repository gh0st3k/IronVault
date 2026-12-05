import { ContactDetails, PatchOperation } from './models';

const FIELDS: readonly (keyof ContactDetails)[] = ['email', 'phone', 'address'];

// The JSON Patch (RFC 6902, course page 15) that turns the contact details the customer last saw into
// the ones they typed. Only the fields that changed go in, and each one is a test of the old value
// followed by the replace: if the record changed meanwhile, the test fails and the API answers 409
// instead of overwriting someone else's change
export function contactPatch(before: ContactDetails, after: ContactDetails): PatchOperation[] {
  return FIELDS.flatMap((field): PatchOperation[] => {
    const value = after[field].trim();
    if (value === before[field]) {
      return [];
    }
    const path: PatchOperation['path'] = `/${field}`;
    return [
      { op: 'test', path, value: before[field] },
      { op: 'replace', path, value },
    ];
  });
}
