import { registerLocaleData } from '@angular/common';
import localeEs from '@angular/common/locales/es';
import localeGl from '@angular/common/locales/gl';
import { InjectionToken, LOCALE_ID, Provider } from '@angular/core';
import { Language } from './language';

// Angular carries the English formats built in; Spanish and Galician need their locale data
registerLocaleData(localeEs);
registerLocaleData(localeGl);

// The date, number and currency pipes follow LOCALE_ID: "€1,373.00" in English, with the en-US formats
// the app always had, and "1.373,00 €" in Spanish and Galician
const LOCALE_IDS: Readonly<Record<Language, string>> = { en: 'en-US', es: 'es', gl: 'gl' };

// The language the app runs in, chosen in main.ts before it starts. Where nobody provides one, as in
// most tests, it is English, the language the templates are written in
export const LANGUAGE = new InjectionToken<Language>('LANGUAGE', {
  providedIn: 'root',
  factory: () => 'en',
});

export function provideLanguage(language: Language): Provider[] {
  return [
    { provide: LANGUAGE, useValue: language },
    { provide: LOCALE_ID, useValue: LOCALE_IDS[language] },
  ];
}
