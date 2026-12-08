import { registerLocaleData } from '@angular/common';
import localeEs from '@angular/common/locales/es';
import localeGl from '@angular/common/locales/gl';
import { Component, LOCALE_ID, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { form, FormField } from '@angular/forms/signals';
import { amountRules } from '../features/transaction/amount';
import { AmountField } from './amount-field';

@Component({
  imports: [FormField, AmountField],
  template: `<iv-amount-field
    [formField]="f.amount"
    [currency]="currency()"
    [balance]="balance()"
  />`,
})
class Host {
  readonly model = signal({ amount: '' });
  readonly currency = signal('EUR');
  readonly balance = signal<number | undefined>(undefined);
  readonly f = form(this.model, (path) => amountRules(path.amount));
}

describe('AmountField', () => {
  async function render(currency = 'EUR', balance?: number) {
    const fixture = TestBed.createComponent(Host);
    fixture.componentInstance.currency.set(currency);
    fixture.componentInstance.balance.set(balance);
    await fixture.whenStable();
    const page: HTMLElement = fixture.nativeElement;
    const input = page.querySelector('input')!;
    async function type(text: string): Promise<void> {
      input.value = text;
      input.dispatchEvent(new Event('input'));
      await fixture.whenStable();
    }
    async function leave(): Promise<void> {
      input.dispatchEvent(new Event('blur'));
      await fixture.whenStable();
    }
    return { fixture, page, input, type, leave };
  }

  it('is labelled Amount and opens the keyboard of numbers', async () => {
    const { page, input } = await render();

    expect(page.querySelector(`label[for="${input.id}"]`)?.textContent?.trim()).toBe('Amount');
    expect(input.getAttribute('inputmode')).toBe('decimal');
  });

  it.each([
    ['EUR', '€'],
    ['GBP', '£'],
    ['USD', '$'],
  ])('writes the amount of an account in %s after %s', async (currency, symbol) => {
    const { page } = await render(currency);

    expect(page.querySelector('.symbol')?.textContent?.trim()).toBe(symbol);
  });

  it.each([
    ['en-US', false],
    ['es', true],
    ['gl', true],
  ])('in %s puts the symbol after the figures: %s', async (locale, after) => {
    registerLocaleData(localeEs);
    registerLocaleData(localeGl);
    TestBed.configureTestingModule({ providers: [{ provide: LOCALE_ID, useValue: locale }] });
    const { page, input } = await render();

    const symbol = page.querySelector('.symbol');
    expect(input.nextElementSibling === symbol).toBe(after);
    expect(input.previousElementSibling === symbol).toBe(!after);
  });

  it('writes the amount into the form as it was typed', async () => {
    const { fixture, type } = await render();

    await type('12,50');

    expect(fixture.componentInstance.model().amount).toBe('12,50');
  });

  it('says what is wrong once the field is left, and links the message to the input', async () => {
    const { page, input, type, leave } = await render();

    await type('12.345');
    expect(page.querySelector('.error')).toBeNull();
    expect(input.getAttribute('aria-invalid')).toBe('false');

    await leave();
    const error = page.querySelector('.error')!;
    expect(error.textContent?.trim()).toBe('Use at most 2 decimals.');
    expect(input.getAttribute('aria-invalid')).toBe('true');
    expect(input.getAttribute('aria-describedby')).toBe(error.id);
  });

  it('shows the balance of the account under the amount, linked to the input', async () => {
    const { page, input } = await render('EUR', 1029.9);

    const balance = page.querySelector('.balance')!;
    expect(balance.textContent?.trim()).toBe('Balance €1,029.90');
    expect(input.getAttribute('aria-describedby')).toBe(balance.id);
  });

  it('shows no balance when the form gives none', async () => {
    const { page, input } = await render();

    expect(page.querySelector('.balance')).toBeNull();
    expect(input.hasAttribute('aria-describedby')).toBe(false);
  });

  it('takes the focus when the form asks for it', async () => {
    const { fixture, input } = await render();

    fixture.componentInstance.f.amount().focusBoundControl();

    expect(document.activeElement).toBe(input);
  });
});
