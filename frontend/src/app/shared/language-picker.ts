import { Component, inject } from '@angular/core';
import { MatIconButton } from '@angular/material/button';
import { MatIcon } from '@angular/material/icon';
import { MatMenu, MatMenuItem, MatMenuTrigger } from '@angular/material/menu';
import { Language, LANGUAGE_KEY, LANGUAGES } from '../core/i18n/language';
import { PageReload } from '../core/i18n/page-reload';
import { LANGUAGE } from '../core/i18n/provide-language';

// The globe that changes the language, on the black frame of every page. Each language is named in its own
// language and spoken in it (lang), and the current one is the checked item of a radio menu. Choosing
// another stores it and reloads: the app reads the stored choice when it starts
@Component({
  selector: 'iv-language-picker',
  imports: [MatIcon, MatIconButton, MatMenu, MatMenuItem, MatMenuTrigger],
  template: `
    <button
      class="globe"
      matIconButton
      type="button"
      i18n-aria-label="@@language.picker"
      aria-label="Language"
      [matMenuTriggerFor]="menu"
    >
      <mat-icon>language</mat-icon>
    </button>
    <mat-menu #menu="matMenu" xPosition="before">
      @for (option of languages; track option.code) {
        <button
          mat-menu-item
          type="button"
          role="menuitemradio"
          [attr.aria-checked]="option.code === current"
          [attr.lang]="option.code"
          (click)="choose(option.code)"
        >
          <mat-icon aria-hidden="true">{{ option.code === current ? 'check' : '' }}</mat-icon>
          <span>{{ option.name }}</span>
        </button>
      }
    </mat-menu>
  `,
  styles: `
    /* The globe takes the white of the black bar it sits on, and its focus ring the bright blue that keeps
       3:1 on black */
    :host {
      display: inline-flex;
      --mat-icon-button-icon-color: currentColor;
      --mat-focus-indicator-border-color: var(--iv-color-blue-bright);
    }

    /* That ring is the only one: the landing outlines whatever has the focus, which drew a second ring */
    .globe:focus-visible {
      outline: none;
    }
  `,
})
export class LanguagePicker {
  protected readonly languages = LANGUAGES;
  protected readonly current = inject(LANGUAGE);
  private readonly page = inject(PageReload);

  protected choose(language: Language): void {
    if (language === this.current) {
      return;
    }
    localStorage.setItem(LANGUAGE_KEY, language);
    this.page.reload();
  }
}
