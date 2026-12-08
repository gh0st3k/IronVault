// Checks that the Spanish and Galician files translate every text the app marks, and nothing more, after
// ng extract-i18n has written the English source to dist/i18n/messages.json (npm run check-translations).
// A translation must keep the placeholders of its source, such as {$INTERPOLATION} for an amount or
// {$START_TAG_STRONG} for a bold part: $localize shows the English text when they do not match. Inside a
// plural or select (ICU) message they lose the $: {VAR_PLURAL, plural, ... {INTERPOLATION} ...}
import { readFileSync } from 'node:fs';

const [source = 'dist/i18n/messages.json', folder = 'public/i18n'] = process.argv.slice(2);
const read = (path) => JSON.parse(readFileSync(path, 'utf8'));
const placeholders = (text) =>
  (text.match(/\{\$[^}]+\}|\{[A-Z][A-Z0-9_]*\}|\{VAR_[A-Z]+/g) ?? []).sort().join(' ');

const english = read(source).translations;
const ids = Object.keys(english);
console.log(`${source}: ${ids.length} texts to translate`);

let problems = 0;
const report = (message) => {
  problems++;
  console.error(`  ${message}`);
};

for (const language of ['es', 'gl']) {
  const file = read(`${folder}/${language}.json`);
  const translated = file.translations;
  if (file.locale !== language) {
    report(`${language}.json: locale is "${file.locale}"`);
  }
  for (const id of ids) {
    if (!translated[id]?.trim()) {
      report(`${language}.json: no translation for ${id} ("${english[id]}")`);
    } else if (placeholders(translated[id]) !== placeholders(english[id])) {
      report(`${language}.json: ${id} does not keep the placeholders of "${english[id]}"`);
    }
  }
  for (const id of Object.keys(translated).filter((id) => !(id in english))) {
    report(`${language}.json: ${id} is no longer in the app`);
  }
  const done = ids.filter((id) => translated[id]?.trim()).length;
  console.log(`${language}: ${done} of ${ids.length} translated`);
}

if (problems > 0) {
  console.error(`${problems} problem(s) in the translations`);
  process.exit(1);
}
