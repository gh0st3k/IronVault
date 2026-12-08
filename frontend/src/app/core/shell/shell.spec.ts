import { BreakpointObserver, BreakpointState } from '@angular/cdk/layout';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatButtonHarness } from '@angular/material/button/testing';
import { MatSidenavHarness } from '@angular/material/sidenav/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { BehaviorSubject, of } from 'rxjs';
import { logInAs } from '../../../testing/log-in';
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
    ]);
  });

  // Cards and transactions read the accounts of the customer logged in, and the administrator is not
  // one: those pages could only show them an error
  it('shows the administrator the audit log, and no cards or transactions of their own', async () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    await logInAs(['ADMIN']);
    const harness = await RouterTestingHarness.create('/');

    const links = mainLinks(harness.fixture.nativeElement);

    expect(links.map((link) => [label(link), link.getAttribute('href')])).toEqual([
      ['Accounts', '/accounts'],
      ['Exchange', '/exchange'],
      ['Audit log', '/audit-log'],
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

    const brand = topBar.querySelector('a.brand [role="img"]');
    expect(brand?.getAttribute('aria-label')).toBe('IronVault');
  });

  it('puts the user menu in the top bar', async () => {
    const harness = await RouterTestingHarness.create('/');

    const topBar: HTMLElement = harness.fixture.nativeElement.querySelector('mat-toolbar');

    expect(topBar.querySelector('iv-user-menu')).not.toBeNull();
  });

  it('puts the notification bell next to the user menu in the top bar', async () => {
    const harness = await RouterTestingHarness.create('/');

    const topBar: HTMLElement = harness.fixture.nativeElement.querySelector('mat-toolbar');

    expect(topBar.querySelector('.top-bar__end iv-notification-bell + iv-user-menu')).not.toBeNull();
  });

  it('puts the language picker in the top bar, before the bell and the user menu', async () => {
    const harness = await RouterTestingHarness.create('/');

    const topBar: HTMLElement = harness.fixture.nativeElement.querySelector('mat-toolbar');

    expect(
      topBar.querySelector(
        '.top-bar__end iv-language-picker + iv-notification-bell + iv-user-menu',
      ),
    ).not.toBeNull();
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

  it('tells assistive technology whether the folded navigation is open', async () => {
    viewportIsNarrow(true);
    const harness = await RouterTestingHarness.create('/');
    const root: HTMLElement = harness.fixture.nativeElement;
    const menuButton = root.querySelector('[aria-label="Open navigation"]')!;
    expect(menuButton.getAttribute('aria-expanded')).toBe('false');

    menuButton.dispatchEvent(new MouseEvent('click'));
    await harness.fixture.whenStable();
    expect(menuButton.getAttribute('aria-expanded')).toBe('true');

    // Escape closes the rail from inside, without going through the button
    root
      .querySelector('mat-sidenav')!
      .dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', keyCode: 27 }));
    await harness.fixture.whenStable();
    expect(menuButton.getAttribute('aria-expanded')).toBe('false');
  });

  it('keeps the menu button in step when the screen turns narrow', async () => {
    const viewport = new BehaviorSubject<BreakpointState>({ matches: false, breakpoints: {} });
    TestBed.overrideProvider(BreakpointObserver, { useValue: { observe: () => viewport } });
    const harness = await RouterTestingHarness.create('/');

    viewport.next({ matches: true, breakpoints: {} });
    await harness.fixture.whenStable();

    const menuButton = harness.fixture.nativeElement.querySelector('[aria-label="Open navigation"]');
    expect(menuButton.getAttribute('aria-expanded')).toBe('false');
  });
});
