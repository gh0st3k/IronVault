// The languages of the web app. Each one is named in its own language, so visitors find theirs whatever
// language the page is in. English is the source: the templates are written in it
export const LANGUAGES = [
  { code: 'en', name: 'English' },
  { code: 'es', name: 'Español' },
  { code: 'gl', name: 'Galego' },
] as const;

export type Language = (typeof LANGUAGES)[number]['code'];

// Where the browser keeps the visitor's choice. A language is no secret, so localStorage is fine for it
export const LANGUAGE_KEY = 'iv-language';

// The choice the visitor stored, when it is one of ours; otherwise the first browser language we have,
// by its primary subtag (gl-ES is Galician); otherwise English
export function chooseLanguage(stored: string | null, preferred: readonly string[]): Language {
  if (isLanguage(stored)) {
    return stored;
  }
  return preferred.map((tag) => tag.split('-')[0].toLowerCase()).find(isLanguage) ?? 'en';
}

// The browser can refuse storage (cookies blocked): then there is no stored choice, and the app still starts
export function storedLanguage(): string | null {
  try {
    return localStorage.getItem(LANGUAGE_KEY);
  } catch {
    return null;
  }
}

function isLanguage(code: string | null): code is Language {
  return LANGUAGES.some((language) => language.code === code);
}
