import { inject } from '@angular/core';
import { CanMatchFn, Router } from '@angular/router';
import { Session } from './session';

// canMatch instead of canActivate: while nobody is logged in the protected routes do not even match,
// so their lazy code is not downloaded. The guards only shape the screens; the API checks the token
// and the role again on every request

export const loggedInGuard: CanMatchFn = () =>
  inject(Session).loggedIn() || inject(Router).parseUrl('/login');

// For the administrator's pages. A customer who types such an address lands on the home page, and
// someone not logged in on the login page
export const adminGuard: CanMatchFn = () => {
  const session = inject(Session);
  if (session.isAdmin()) {
    return true;
  }
  return inject(Router).parseUrl(session.loggedIn() ? '/' : '/login');
};

// For the login page. Someone already logged in has nothing to do there and goes to the home page,
// so a second login can never run on top of a live session
export const guestGuard: CanMatchFn = () =>
  !inject(Session).loggedIn() || inject(Router).parseUrl('/');
