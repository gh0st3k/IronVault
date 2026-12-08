import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { GuestFrame } from './guest-frame';

@Component({
  imports: [GuestFrame],
  template: '<iv-guest-frame><h1>Log in</h1></iv-guest-frame>',
})
class Host {}

describe('GuestFrame', () => {
  async function render(): Promise<HTMLElement> {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    const fixture = TestBed.createComponent(Host);
    await fixture.whenStable();
    return fixture.nativeElement;
  }

  it('puts the page in the main landmark and leaves no side rail', async () => {
    const page = await render();

    expect(page.querySelector('main h1')?.textContent).toBe('Log in');
    expect(page.querySelector('nav')).toBeNull();
    expect(page.querySelector('.rail')).toBeNull();
  });

  it('lays the page over a backdrop that screen readers skip, with no photo or side panel', async () => {
    const page = await render();

    expect(page.querySelector('.backdrop')?.getAttribute('aria-hidden')).toBe('true');
    expect(page.querySelector('img')).toBeNull();
    expect(page.querySelector('aside')).toBeNull();
  });

  it('offers the language picker in the bar, across from the brand', async () => {
    const page = await render();

    expect(page.querySelector('header a.home + iv-language-picker')).not.toBeNull();
  });

  it('links the brand back to the landing page', async () => {
    const page = await render();
    const home = page.querySelector('header a.home');

    expect(home?.querySelector('iv-brand')).not.toBeNull();
    expect(home?.getAttribute('href')).toBe('/');
    expect(home?.getAttribute('aria-label')).toBe('IronVault, back to the home page');
  });
});
