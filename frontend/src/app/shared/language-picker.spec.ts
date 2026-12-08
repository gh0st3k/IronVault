import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { TestBed } from '@angular/core/testing';
import { MatMenuHarness } from '@angular/material/menu/testing';
import { Language, LANGUAGE_KEY } from '../core/i18n/language';
import { PageReload } from '../core/i18n/page-reload';
import { provideLanguage } from '../core/i18n/provide-language';
import { LanguagePicker } from './language-picker';

describe('LanguagePicker', () => {
  let reloads: number;

  // The app runs in the given language; the page reload is counted instead of done, which jsdom cannot
  async function openPicker(language: Language): Promise<MatMenuHarness> {
    reloads = 0;
    TestBed.configureTestingModule({
      providers: [
        provideLanguage(language),
        { provide: PageReload, useValue: { reload: () => reloads++ } },
      ],
    });
    const fixture = TestBed.createComponent(LanguagePicker);
    const menu = await TestbedHarnessEnvironment.loader(fixture).getHarness(MatMenuHarness);
    await menu.open();
    return menu;
  }

  afterEach(() => localStorage.removeItem(LANGUAGE_KEY));

  it('opens from a button labelled for assistive technology', async () => {
    const menu = await openPicker('en');

    expect(await (await menu.host()).getAttribute('aria-label')).toBe('Language');
    expect(await menu.isOpen()).toBe(true);
  });

  it('names each language in its own language', async () => {
    const items = await (await openPicker('en')).getItems();

    // The check mark of the current one is an icon, hidden from screen readers: not part of the name
    const names = items.map(async (item) => (await item.host()).text({ exclude: 'mat-icon' }));
    expect(await Promise.all(names)).toEqual(['English', 'Español', 'Galego']);
    // So a screen reader says "Español" with a Spanish voice
    expect(
      await Promise.all(items.map(async (item) => (await item.host()).getAttribute('lang'))),
    ).toEqual(['en', 'es', 'gl']);
  });

  it('marks the language the app runs in as the chosen one', async () => {
    const items = await (await openPicker('gl')).getItems();
    const hosts = await Promise.all(items.map((item) => item.host()));

    expect(await Promise.all(hosts.map((host) => host.getAttribute('role')))).toEqual([
      'menuitemradio',
      'menuitemradio',
      'menuitemradio',
    ]);
    expect(await Promise.all(hosts.map((host) => host.getAttribute('aria-checked')))).toEqual([
      'false',
      'false',
      'true',
    ]);
  });

  it('stores the language chosen and reloads the page in it', async () => {
    const menu = await openPicker('en');

    await menu.clickItem({ text: /Español$/ });

    expect(localStorage.getItem('iv-language')).toBe('es');
    expect(reloads).toBe(1);
  });

  it('leaves the page alone when the language chosen is the one it is in', async () => {
    const menu = await openPicker('gl');

    await menu.clickItem({ text: /Galego$/ });

    expect(localStorage.getItem('iv-language')).toBeNull();
    expect(reloads).toBe(0);
  });
});
