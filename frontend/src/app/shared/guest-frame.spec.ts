import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { GuestFrame } from './guest-frame';

@Component({
  imports: [GuestFrame],
  template: '<iv-guest-frame><h1>Log in</h1></iv-guest-frame>',
})
class Host {}

describe('GuestFrame', () => {
  it('puts the page in the main landmark under the bar with the brand', async () => {
    const fixture = TestBed.createComponent(Host);
    await fixture.whenStable();
    const page: HTMLElement = fixture.nativeElement;

    expect(page.querySelector('header iv-brand')).not.toBeNull();
    expect(page.querySelector('main h1')?.textContent).toBe('Log in');
    expect(page.querySelector('nav')).toBeNull();
  });
});
