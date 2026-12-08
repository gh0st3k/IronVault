import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { form, FormField, required, validate } from '@angular/forms/signals';
import { MatFormFieldHarness } from '@angular/material/form-field/testing';
import { IbanField, ibanProblem } from './iban-field';

@Component({
  imports: [FormField, IbanField],
  template: `<iv-iban-field [formField]="f.iban" label="To" />`,
})
class Host {
  readonly model = signal({ iban: '' });
  readonly f = form(this.model, (path) => {
    required(path.iban, { message: 'Enter the IBAN.' });
    validate(path.iban, ({ value }) => ibanProblem(value()));
  });
}

describe('IbanField', () => {
  async function render() {
    const fixture = TestBed.createComponent(Host);
    await fixture.whenStable();
    const page: HTMLElement = fixture.nativeElement;
    const input = page.querySelector('input')!;
    const field = await TestbedHarnessEnvironment.loader(fixture).getHarness(MatFormFieldHarness);
    // Types or deletes like a browser does: the new text with the caret in it, then the input event
    async function edit(text: string, caret = text.length, inputType = 'insertText') {
      input.value = text;
      input.setSelectionRange(caret, caret);
      input.dispatchEvent(new InputEvent('input', { inputType }));
      await fixture.whenStable();
    }
    return { fixture, page, input, field, edit };
  }

  it('puts what is typed in groups of four, in capitals, and gives the form that text', async () => {
    const { fixture, input, edit } = await render();

    await edit('es9121000418');

    expect(input.value).toBe('ES91 2100 0418');
    expect(fixture.componentInstance.model().iban).toBe('ES91 2100 0418');
  });

  it('keeps the caret after the character just typed in the middle', async () => {
    const { input, edit } = await render();
    await edit('ES91 2100 0418');

    // A 5 typed after "ES91 2" pushes the rest of the groups along
    await edit('ES91 25100 0418', 7);

    expect(input.value).toBe('ES91 2510 0041 8');
    expect(input.selectionStart).toBe(7);
  });

  it('takes the character before a space when backspace removes the space', async () => {
    const { input, edit } = await render();
    await edit('ES91 2100');

    // Backspace with the caret just after the space of "ES91 |2100"
    await edit('ES912100', 4, 'deleteContentBackward');

    expect(input.value).toBe('ES92 100');
    expect(input.selectionStart).toBe(3);
  });

  it('cleans an IBAN pasted with the word IBAN, dashes or line breaks', async () => {
    const { input, edit } = await render();

    await edit('IBAN ES91-2100-0418\n4502 0005 1332', 34, 'insertFromPaste');

    expect(input.value).toBe('ES91 2100 0418 4502 0005 1332');
    expect(input.selectionStart).toBe(input.value.length);
  });

  it('waits until the field is left to judge an IBAN that is not complete', async () => {
    const { input, field, edit, fixture } = await render();

    await edit('ES91 2100');
    expect(await field.getTextErrors()).toEqual([]);

    input.dispatchEvent(new Event('blur'));
    await fixture.whenStable();
    expect(await field.getTextErrors()).toEqual([
      'A Spanish IBAN has 24 characters: ES and 22 digits.',
    ]);
  });

  it('says at once that a complete Spanish IBAN has a typo', async () => {
    const { input, field, edit, page } = await render();

    await edit('ES91 2100 0418 4502 0005 1333');

    expect(await field.getTextErrors()).toEqual(['This IBAN is not valid. Check each character.']);
    expect(input.getAttribute('aria-invalid')).toBe('true');
    expect(page.querySelector('.verified')).toBeNull();
  });

  it('ticks a complete IBAN whose check digits are right, and says so to a screen reader', async () => {
    const { field, edit, page } = await render();

    await edit('ES91 2100 0418 4502 0005 1332');

    expect(await field.getTextErrors()).toEqual([]);
    // In place of the help line, which Material reads out when it changes
    const tick = page.querySelector('[aria-live="polite"] .verified');
    expect(tick?.textContent).toContain('The check digits are right');
  });

  it('takes the focus when the form asks for it', async () => {
    const { fixture, input } = await render();

    fixture.componentInstance.f.iban().focusBoundControl();

    expect(document.activeElement).toBe(input);
  });
});

describe('ibanProblem', () => {
  it('leaves an empty IBAN to the required rule', () => {
    expect(ibanProblem('')).toBeUndefined();
  });

  it('accepts an IBAN whose check digits are right, typed with spaces', () => {
    expect(ibanProblem('ES91 2100 0418 4502 0005 1332')).toBeUndefined();
  });

  it('asks for an IBAN when the text does not have its shape', () => {
    expect(ibanProblem('ES91')).toEqual({
      kind: 'iban',
      message: 'Enter an IBAN such as ES91 2100 0418 4502 0005 1332.',
    });
  });

  it('says how long a Spanish IBAN is when one is too short or too long', () => {
    for (const value of ['ES91 2100 0418', 'ES91 2100 0418 4502 0005 1332 1']) {
      expect(ibanProblem(value)).toEqual({
        kind: 'length',
        message: 'A Spanish IBAN has 24 characters: ES and 22 digits.',
      });
    }
  });

  it('refuses an IBAN whose check digits are wrong', () => {
    expect(ibanProblem('ES9121000418450200051333')).toEqual({
      kind: 'checksum',
      message: 'This IBAN is not valid. Check each character.',
    });
  });
});
