import { loadTranslations } from '@angular/localize';
import { Language } from './language';

// The format ng extract-i18n --format=json writes, which the translated files in public/i18n keep
interface TranslationFile {
  readonly locale: string;
  readonly translations: Record<string, string>;
}

// Loads the translations of a language before the app starts: $localize translates each text once, the
// first time it is read, so they have to be there by then. English, the language of the templates, needs
// none. A file that cannot be fetched or read leaves the app in English rather than blank
export async function loadLanguage(
  language: Language,
  fetchFile: typeof fetch = fetch,
): Promise<Language> {
  if (language === 'en') {
    return 'en';
  }
  try {
    // no-cache makes the browser check its copy with the server, so after a deployment the texts are
    // never older than the app
    const response = await fetchFile(`/i18n/${language}.json`, { cache: 'no-cache' });
    if (!response.ok) {
      return 'en';
    }
    const file: TranslationFile = await response.json();
    loadTranslations(file.translations);
    return language;
  } catch {
    return 'en';
  }
}
