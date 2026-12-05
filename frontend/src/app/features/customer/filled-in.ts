import { PathKind, required, SchemaPath, SchemaPathRules, validate } from '@angular/forms/signals';

// Required, as the API's @NotBlank means it: the required rule only refuses an empty value, and a
// value of only spaces would reach the API empty once trimmed, or blank for a password
export function filledIn<TPathKind extends PathKind>(
  path: SchemaPath<string, SchemaPathRules.Supported, TPathKind>,
  message: string,
): void {
  required(path, { message });
  validate(path, ({ value }) =>
    value() !== '' && value().trim() === '' ? { kind: 'required', message } : undefined,
  );
}
