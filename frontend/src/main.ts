/// <reference types="@angular/localize" />

import { mergeApplicationConfig } from '@angular/core';
import { bootstrapApplication } from '@angular/platform-browser';
import { chooseLanguage, storedLanguage } from './app/core/i18n/language';
import { loadLanguage } from './app/core/i18n/load-language';
import { provideLanguage } from './app/core/i18n/provide-language';

// The language comes before the app. Its translations must be loaded before any text is read, and some
// modules read theirs as soon as they load (the route titles), so the app is imported only after that
async function start(): Promise<void> {
  const language = await loadLanguage(chooseLanguage(storedLanguage(), navigator.languages));
  // Screen readers pick their voice from it, and the browser does not offer to translate the page
  document.documentElement.lang = language;
  const [{ App }, { appConfig }] = await Promise.all([
    import('./app/app'),
    import('./app/app.config'),
  ]);
  await bootstrapApplication(
    App,
    mergeApplicationConfig(appConfig, { providers: [provideLanguage(language)] }),
  );
}

start().catch((err) => console.error(err));
