import { inject } from '@angular/core';
import { CanMatchFn, Router } from '@angular/router';
import { Session } from './session';

// canMatch instead of canActivate: while nobody is logged in the protected routes do not even match,
// so their lazy code is not downloaded. The guards only shape the screens; the API checks the token
// and the role again on every request

// A token past its expiry time is no session at all: the API would reject it. It ends here, with the
// notice that tells the user why they are back on the login page
function stillLoggedIn(session: Session): boolean {
  if (session.hasExpired()) {
    session.expire();
  }
  return session.loggedIn();
}

export const loggedInGuard: CanMatchFn = () =>
  stillLoggedIn(inject(Session)) || inject(Router).parseUrl('/login');

// For the administrator's pages. A customer who types such an address lands on the home page, and
// someone not logged in on the login page
export const adminGuard: CanMatchFn = () => {
  const session = inject(Session);
  if (!stillLoggedIn(session)) {
    return inject(Router).parseUrl('/login');
  }
  return session.isAdmin() || inject(Router).parseUrl('/');
};

// For the pages of someone not logged in: log in and register. Someone already logged in has nothing
// to do there and goes to the home page, so a second login, or a new account, can never be made on
// top of a live session
export const guestGuard: CanMatchFn = () =>
  !stillLoggedIn(inject(Session)) || inject(Router).parseUrl('/');
