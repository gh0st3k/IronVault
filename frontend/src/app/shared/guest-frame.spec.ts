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

  it('shows the poster and the headline in the iron panel', async () => {
    const page = await render();
    const panel = page.querySelector('aside.panel');

    expect(panel?.querySelector('img.poster')?.getAttribute('src')).toBe('landing/hero.jpg');
    expect(panel?.querySelector('.headline')?.textContent).toBe('Every euro, accounted for.');
  });

  it('links the brand and the panel back to the landing page', async () => {
    const page = await render();

    expect(page.querySelector('header a.home iv-brand')).not.toBeNull();
    expect(page.querySelector('header a.home')?.getAttribute('href')).toBe('/');
    expect(page.querySelector('aside.panel a.back')?.getAttribute('href')).toBe('/');
  });
});
