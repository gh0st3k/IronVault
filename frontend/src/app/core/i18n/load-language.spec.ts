import { clearTranslations } from '@angular/localize';
import { loadLanguage } from './load-language';

// The web server's side: one answer for every request, and the requests it got
function server(answer: () => Promise<Response>) {
  const requests: [string, RequestCache | undefined][] = [];
  const fetchFile = (url: RequestInfo | URL, init?: RequestInit) => {
    requests.push([String(url), init?.cache]);
    return answer();
  };
  return { fetchFile: fetchFile as typeof fetch, requests };
}

const spanish = { locale: 'es', translations: { 'test.greeting': 'Hola, {$name}' } };

describe('loadLanguage', () => {
  afterEach(() => clearTranslations());

  it('loads the Spanish file, so translated text comes out in Spanish', async () => {
    const { fetchFile, requests } = server(async () => Response.json(spanish));
    const name = 'Lucía';

    expect(await loadLanguage('es', fetchFile)).toBe('es');
    // After a deployment the browser must not keep an old file: it asks the server each time
    expect(requests).toEqual([['/i18n/es.json', 'no-cache']]);
    expect($localize`:@@test.greeting:Hello, ${name}:name:`).toBe('Hola, Lucía');
  });

  it('asks for no file in English, the language of the templates', async () => {
    const { fetchFile, requests } = server(async () => Response.json(spanish));

    expect(await loadLanguage('en', fetchFile)).toBe('en');
    expect(requests).toEqual([]);
  });

  it('starts in English when the file is missing', async () => {
    const { fetchFile } = server(async () => new Response('Not found', { status: 404 }));

    expect(await loadLanguage('gl', fetchFile)).toBe('en');
    expect($localize`:@@test.greeting:Hello`).toBe('Hello');
  });

  // nginx answers any unknown path with index.html, so a missing file can come back as a page
  it('starts in English when the answer is not a translation file', async () => {
    const { fetchFile } = server(async () => new Response('<!doctype html><html></html>'));

    expect(await loadLanguage('gl', fetchFile)).toBe('en');
  });

  it('starts in English when the server cannot be reached', async () => {
    const { fetchFile } = server(() => Promise.reject(new TypeError('Failed to fetch')));

    expect(await loadLanguage('es', fetchFile)).toBe('en');
  });
});
