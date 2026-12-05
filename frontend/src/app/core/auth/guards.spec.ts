import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { adminGuard, loggedInGuard } from './guards';
import { Session } from './session';

@Component({ template: '' })
class Blank {}

// The guards only read the session, so a stand-in with the two signals they use is enough
function withSession(loggedIn: boolean, isAdmin = false) {
  TestBed.configureTestingModule({
    providers: [
      provideRouter([
        { path: 'login', component: Blank },
        { path: 'admin', canMatch: [adminGuard], component: Blank },
        { path: '', canMatch: [loggedInGuard], children: [{ path: '**', component: Blank }] },
      ]),
      { provide: Session, useValue: { loggedIn: signal(loggedIn), isAdmin: signal(isAdmin) } },
    ],
  });
}

describe('loggedInGuard', () => {
  it('sends an anonymous user to the login page', async () => {
    withSession(false);

    await RouterTestingHarness.create('/accounts');

    expect(TestBed.inject(Router).url).toBe('/login');
  });

  it('lets a logged-in user in', async () => {
    withSession(true);

    await RouterTestingHarness.create('/accounts');

    expect(TestBed.inject(Router).url).toBe('/accounts');
  });
});

describe('adminGuard', () => {
  it('lets the administrator in', async () => {
    withSession(true, true);

    await RouterTestingHarness.create('/admin');

    expect(TestBed.inject(Router).url).toBe('/admin');
  });

  it('sends a customer back to the home page', async () => {
    withSession(true, false);

    await RouterTestingHarness.create('/admin');

    expect(TestBed.inject(Router).url).toBe('/');
  });

  it('sends an anonymous user to the login page', async () => {
    withSession(false);

    await RouterTestingHarness.create('/admin');

    expect(TestBed.inject(Router).url).toBe('/login');
  });
});
