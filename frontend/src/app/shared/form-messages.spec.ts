import { clearTranslations, loadTranslations } from '@angular/localize';
import { atMost } from './form-messages';

describe('atMost', () => {
  afterEach(() => clearTranslations());

  it('names the longest value the field takes', () => {
    expect(atMost(100)).toBe('Use at most 100 characters.');
  });

  it('keeps the number where the translation puts it', () => {
    loadTranslations({ 'form.atMost': 'Usa como máximo {$max} caracteres.' });

    expect(atMost(20)).toBe('Usa como máximo 20 caracteres.');
  });
});
