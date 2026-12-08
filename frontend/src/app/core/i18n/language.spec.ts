import { chooseLanguage, LANGUAGE_KEY, storedLanguage } from './language';

describe('chooseLanguage', () => {
  it('keeps the choice the visitor stored, whatever the browser prefers', () => {
    expect(chooseLanguage('gl', ['es-ES', 'en'])).toBe('gl');
  });

  it('takes Spanish for a browser set to es-ES', () => {
    expect(chooseLanguage(null, ['es-ES', 'en'])).toBe('es');
  });

  it('takes Galician for a browser set to gl-ES', () => {
    expect(chooseLanguage(null, ['gl-ES'])).toBe('gl');
  });

  it('takes the first browser language it has, skipping the others', () => {
    expect(chooseLanguage(null, ['fr-FR', 'GL', 'es'])).toBe('gl');
  });

  it('falls back to English for a browser language it does not have', () => {
    expect(chooseLanguage(null, ['fr-FR'])).toBe('en');
    expect(chooseLanguage(null, [])).toBe('en');
  });

  it('ignores a stored value that is not one of its languages', () => {
    expect(chooseLanguage('de', ['es-ES'])).toBe('es');
    expect(chooseLanguage('ES', ['gl-ES'])).toBe('gl');
  });
});

describe('storedLanguage', () => {
  afterEach(() => {
    localStorage.removeItem(LANGUAGE_KEY);
    vi.restoreAllMocks();
  });

  it('reads the choice saved under iv-language', () => {
    localStorage.setItem('iv-language', 'es');

    expect(storedLanguage()).toBe('es');
  });

  // Some browsers refuse storage altogether (cookies blocked): the app must still start
  it('answers nothing when the browser refuses storage', () => {
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
      throw new DOMException('The operation is insecure.', 'SecurityError');
    });

    expect(storedLanguage()).toBeNull();
  });
});
