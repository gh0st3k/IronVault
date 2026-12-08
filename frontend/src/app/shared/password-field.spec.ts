import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { form, FormField, minLength, required } from '@angular/forms/signals';
import { MatFormFieldHarness } from '@angular/material/form-field/testing';
import { MatInputHarness } from '@angular/material/input/testing';
import { PasswordField, PasswordRule } from './password-field';

const RULES: readonly PasswordRule[] = [
  { label: 'At least 8 characters', met: (password) => password.length >= 8 },
  { label: 'Not only spaces', met: (password) => password.trim() !== '' },
];

@Component({
  imports: [FormField, PasswordField],
  template: `<iv-password-field [formField]="f.password" [rules]="rules()" />`,
})
class Host {
  readonly model = signal({ password: '' });
  readonly rules = signal<readonly PasswordRule[]>([]);
  readonly f = form(this.model, (path) => {
    required(path.password, { message: 'Choose a password.' });
    minLength(path.password, 8, { message: 'Use 8 to 128 characters.' });
  });
}

describe('PasswordField', () => {
  async function render(rules: readonly PasswordRule[] = []) {
    const fixture = TestBed.createComponent(Host);
    fixture.componentInstance.rules.set(rules);
    await fixture.whenStable();
    const loader = TestbedHarnessEnvironment.loader(fixture);
    const input = await loader.getHarness(MatInputHarness);
    const field = await loader.getHarness(MatFormFieldHarness);
    const page: HTMLElement = fixture.nativeElement;
    return { fixture, input, field, page };
  }

  it('hides what is typed until the eye button is pressed, and hides it again', async () => {
    const { fixture, input, page } = await render();
    const eye = page.querySelector<HTMLButtonElement>('button[aria-label="Show password"]')!;
    expect(await input.getType()).toBe('password');
    expect(eye.getAttribute('aria-pressed')).toBe('false');

    eye.click();
    await fixture.whenStable();
    expect(await input.getType()).toBe('text');
    expect(eye.getAttribute('aria-pressed')).toBe('true');

    eye.click();
    await fixture.whenStable();
    expect(await input.getType()).toBe('password');
  });

  it('writes what is typed into the form', async () => {
    const { fixture, input } = await render();

    await input.setValue('correct-horse');

    expect(fixture.componentInstance.model().password).toBe('correct-horse');
  });

  it('says nothing before the field is left, then shows the error of the form', async () => {
    const { input, field } = await render();

    await input.setValue('short');
    expect(await field.getTextErrors()).toEqual([]);

    await input.blur();
    expect(await field.getTextErrors()).toEqual(['Use 8 to 128 characters.']);
    expect(await (await input.host()).getAttribute('aria-invalid')).toBe('true');
  });

  it('shows the error of every field after a refused submit, left or not', async () => {
    const { fixture, field } = await render();

    fixture.componentInstance.f().markAsTouched();
    await fixture.whenStable();

    expect(await field.getTextErrors()).toEqual(['Choose a password.']);
  });

  it('ticks each rule as the password meets it, and links the list to the input', async () => {
    const { input, page } = await render(RULES);
    const items = () => [...page.querySelectorAll('.rules li')];
    expect(items().map((item) => item.classList.contains('met'))).toEqual([false, false]);

    await input.setValue('        ');
    expect(items().map((item) => item.classList.contains('met'))).toEqual([true, false]);

    await input.setValue('correct-horse');
    expect(items().map((item) => item.classList.contains('met'))).toEqual([true, true]);
    expect(items()[0].textContent).toContain('(done)');

    const list = page.querySelector('.rules')!;
    const describedBy = (await (await input.host()).getAttribute('aria-describedby')) ?? '';
    expect(describedBy.split(' ')).toContain(list.id);
  });

  it('shows no list when there are no rules, as to log in', async () => {
    const { page } = await render();

    expect(page.querySelector('.rules')).toBeNull();
  });

  it('takes the focus when the form asks for it', async () => {
    const { fixture, page } = await render();

    fixture.componentInstance.f.password().focusBoundControl();

    expect(document.activeElement).toBe(page.querySelector('input'));
  });
});
