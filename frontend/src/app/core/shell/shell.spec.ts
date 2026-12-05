import { BreakpointObserver, BreakpointState } from '@angular/cdk/layout';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatButtonHarness } from '@angular/material/button/testing';
import { MatSidenavHarness } from '@angular/material/sidenav/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { of } from 'rxjs';
import { Shell } from './shell';

@Component({ template: '' })
class Blank {}

function mainLinks(root: HTMLElement): HTMLAnchorElement[] {
  return Array.from(root.querySelectorAll<HTMLAnchorElement>('nav[aria-label="Main"] a'));
}

function label(link: HTMLAnchorElement): string {
  return link.querySelector('.rail-link__label')?.textContent?.trim() ?? '';
}

// The shell asks the breakpoint observer whether the viewport is narrow; the tests answer for it
function viewportIsNarrow(matches: boolean) {
  const state: BreakpointState = { matches, breakpoints: {} };
  TestBed.overrideProvider(BreakpointObserver, { useValue: { observe: () => of(state) } });
}

describe('Shell', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: '', component: Shell, children: [{ path: '**', component: Blank }] }]),
      ],
    });
  });

  it('shows a link to every section in the main navigation', async () => {
    const harness = await RouterTestingHarness.create('/');

    const links = mainLinks(harness.fixture.nativeElement);

    expect(links.map((link) => [label(link), link.getAttribute('href')])).toEqual([
      ['Accounts', '/accounts'],
      ['Cards', '/cards'],
      ['Transactions', '/transactions'],
      ['Exchange', '/exchange'],
      ['Notifications', '/notifications'],
      ['Profile', '/customers'],
    ]);
  });

  it('marks the link of the current page for assistive technology', async () => {
    const harness = await RouterTestingHarness.create('/cards');

    const links = mainLinks(harness.fixture.nativeElement);

    expect(links.find((link) => label(link) === 'Cards')?.getAttribute('aria-current')).toBe('page');
    expect(links.find((link) => label(link) === 'Accounts')?.hasAttribute('aria-current')).toBe(false);
  });

  it('shows the brand name in the top bar', async () => {
    const harness = await RouterTestingHarness.create('/');

    const topBar: HTMLElement = harness.fixture.nativeElement.querySelector('mat-toolbar');

    expect(topBar.textContent).toContain('IronVault');
  });

  it('puts the user menu in the top bar', async () => {
    const harness = await RouterTestingHarness.create('/');

    const topBar: HTMLElement = harness.fixture.nativeElement.querySelector('mat-toolbar');

    expect(topBar.querySelector('iv-user-menu')).not.toBeNull();
  });

  it('keeps the navigation open beside the page on a wide screen', async () => {
    viewportIsNarrow(false);
    const harness = await RouterTestingHarness.create('/');
    const loader = TestbedHarnessEnvironment.loader(harness.fixture);

    const rail = await loader.getHarness(MatSidenavHarness);

    expect(await rail.getMode()).toBe('side');
    expect(await rail.isOpen()).toBe(true);
    expect(await loader.getHarnessOrNull(MatButtonHarness.with({ selector: '[aria-label="Open navigation"]' }))).toBeNull();
  });

  it('folds the navigation behind a menu button on a narrow screen', async () => {
    viewportIsNarrow(true);
    const harness = await RouterTestingHarness.create('/');
    const loader = TestbedHarnessEnvironment.loader(harness.fixture);
    const rail = await loader.getHarness(MatSidenavHarness);
    expect(await rail.getMode()).toBe('over');
    expect(await rail.isOpen()).toBe(false);

    await (await loader.getHarness(MatButtonHarness.with({ selector: '[aria-label="Open navigation"]' }))).click();

    expect(await rail.isOpen()).toBe(true);
  });
});
