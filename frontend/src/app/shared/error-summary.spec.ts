import { Component, signal, viewChild } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { form, FormField, minLength, required } from '@angular/forms/signals';
import { MatInput } from '@angular/material/input';
import { ErrorSummary } from './error-summary';

@Component({
  imports: [ErrorSummary, FormField, MatInput],
  template: `
    <iv-error-summary [errors]="f().errorSummary()" />
    <input matInput aria-label="Name" [formField]="f.name" />
    <input matInput aria-label="Surname" [formField]="f.surname" />
  `,
})
class Host {
  readonly model = signal({ name: '', surname: 'Souto' });
  readonly f = form(this.model, (path) => {
    required(path.name, { message: 'Enter your name.' });
    minLength(path.name, 2, { message: 'Use at least 2 letters.' });
    required(path.surname, { message: 'Enter your surname.' });
  });
  readonly summary = viewChild.required(ErrorSummary);
}

describe('ErrorSummary', () => {
  async function render() {
    const fixture = TestBed.createComponent(Host);
    await fixture.whenStable();
    const page: HTMLElement = fixture.nativeElement;
    return { fixture, page, host: fixture.componentInstance };
  }

  it('lists the first error of each field that has one, under a title that names the group', async () => {
    const { page, host, fixture } = await render();
    host.model.set({ name: '', surname: '' });
    await fixture.whenStable();

    const group = page.querySelector('[role="group"]')!;
    const title = page.querySelector('.title')!;
    expect(group.getAttribute('aria-labelledby')).toBe(title.id);
    expect(title.textContent?.trim()).toBe('Check these before you go on');
    expect([...page.querySelectorAll('li')].map((item) => item.textContent?.trim())).toEqual([
      'Enter your name.',
      'Enter your surname.',
    ]);
  });

  it('shows nothing when there is nothing to fix', async () => {
    const { page, host, fixture } = await render();
    host.model.set({ name: 'Ana', surname: 'Souto' });
    await fixture.whenStable();

    expect(page.querySelector('[role="group"]')).toBeNull();
  });

  it('takes the focus when the form asks, so the list is read at once', async () => {
    const { page, host } = await render();

    host.summary().focus();

    expect(document.activeElement).toBe(page.querySelector('[role="group"]'));
  });

  it('takes the person to the field of a message', async () => {
    const { page } = await render();

    page.querySelector<HTMLButtonElement>('li button')!.click();

    expect(document.activeElement).toBe(page.querySelector('input[aria-label="Name"]'));
  });
});
