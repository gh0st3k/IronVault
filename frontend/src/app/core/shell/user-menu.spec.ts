import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { TestBed } from '@angular/core/testing';
import { MatMenuHarness } from '@angular/material/menu/testing';
import { provideRouter } from '@angular/router';
import { UserMenu } from './user-menu';

describe('UserMenu', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
  });

  it('opens from a labelled button in the top bar', async () => {
    const fixture = TestBed.createComponent(UserMenu);
    const loader = TestbedHarnessEnvironment.loader(fixture);

    const menu = await loader.getHarness(MatMenuHarness.with({ selector: '[aria-label="User menu"]' }));
    await menu.open();

    expect(await menu.isOpen()).toBe(true);
  });

  it('offers to log in while nobody is logged in', async () => {
    const fixture = TestBed.createComponent(UserMenu);
    const menu = await TestbedHarnessEnvironment.loader(fixture).getHarness(MatMenuHarness);

    await menu.open();
    const items = await menu.getItems();

    // The text of an item also holds the name of its icon, which is hidden from screen readers
    expect(await Promise.all(items.map((item) => item.getText()))).toEqual([
      expect.stringMatching(/Log in$/),
    ]);
    expect(await (await items[0].host()).getAttribute('href')).toBe('/login');
  });
});
