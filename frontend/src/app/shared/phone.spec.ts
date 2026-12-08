import { BreakpointObserver, BreakpointState } from '@angular/cdk/layout';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { BehaviorSubject } from 'rxjs';
import { onPhone, PHONE_VIEWPORT } from './phone';

@Component({ template: '' })
class Host {
  readonly phone = onPhone();
}

describe('onPhone', () => {
  it('follows the viewport as it narrows and widens', () => {
    const viewport = new BehaviorSubject<BreakpointState>({ matches: false, breakpoints: {} });
    const asked: string[] = [];
    TestBed.overrideProvider(BreakpointObserver, {
      useValue: {
        observe: (query: string) => {
          asked.push(query);
          return viewport;
        },
      },
    });
    const host = TestBed.createComponent(Host).componentInstance;

    expect(host.phone()).toBe(false);
    viewport.next({ matches: true, breakpoints: {} });
    expect(host.phone()).toBe(true);
    expect(asked).toEqual([PHONE_VIEWPORT]);
  });
});
