import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, LOCALE_ID } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Language } from './language';
import { LANGUAGE, provideLanguage } from './provide-language';

// An amount and a date as any page shows them: through the pipes, which follow LOCALE_ID
@Component({
  imports: [CurrencyPipe, DatePipe],
  template: `{{ 1373 | currency: 'EUR' }} · {{ day | date: 'longDate' }}`,
})
class Figures {
  protected readonly day = new Date(2026, 11, 9);
}

describe('provideLanguage', () => {
  async function figuresIn(language: Language): Promise<string> {
    TestBed.configureTestingModule({ providers: [provideLanguage(language)] });
    const fixture = TestBed.createComponent(Figures);
    await fixture.whenStable();
    return fixture.nativeElement.textContent;
  }

  it('keeps the English formats of the app in English', async () => {
    expect(await figuresIn('en')).toBe('€1,373.00 · December 9, 2026');
    expect(TestBed.inject(LOCALE_ID)).toBe('en-US');
  });

  it('formats amounts and dates the Spanish way in Spanish', async () => {
    expect(await figuresIn('es')).toBe('1.373,00 € · 9 de diciembre de 2026');
    expect(TestBed.inject(LOCALE_ID)).toBe('es');
  });

  it('formats amounts and dates the Galician way in Galician', async () => {
    expect(await figuresIn('gl')).toBe('1.373,00 € · 9 de decembro de 2026');
    expect(TestBed.inject(LOCALE_ID)).toBe('gl');
  });

  it('tells the app which language it runs in', () => {
    TestBed.configureTestingModule({ providers: [provideLanguage('gl')] });

    expect(TestBed.inject(LANGUAGE)).toBe('gl');
  });
});
