// "Use at most 100 characters.": the message of a maxLength check, written once for every form. A
// function, so the text is read when the form is built, in the language of the app
export function atMost(max: number): string {
  return $localize`:@@form.atMost:Use at most ${max}:max: characters.`;
}
