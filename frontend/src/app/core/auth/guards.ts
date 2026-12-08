import { inject } from '@angular/core';
import { CanMatchFn, Router } from '@angular/router';
import { Session } from './session';

// canMatch instead of canActivate: while nobody is logged in the protected routes do not even match,
// so their lazy code is not downloaded. The guards only shape the screens; the API checks the token
// and the role again on every request

// A token past its expiry time is no session by itself: the API would reject it. The refresh cookie
// may still renew it; only when the API refuses does the session end here, with the notice that tells
// the user why they are back on the login page. When the API cannot be reached the session stays,
// and the page shows the error of its own requests
async function stillLoggedIn(session: Session): Promise<boolean> {
  if (session.hasExpired()) {
    const token = session.token();
    try {
      // Only the session that asked: one the user left meanwhile ends without a notice
      if (!(await session.refresh()) && session.token() === token) {
        session.expire();
      }
    } catch {
      // Nothing is known about the session yet: it is not ended for a passing failure
    }
  }
  return session.loggedIn();
}

export const loggedInGuard: CanMatchFn = async () => {
  const router = inject(Router);
  return (await stillLoggedIn(inject(Session))) || router.parseUrl('/login');
};

// For the administrator's pages. A customer who types such an address lands on the home page, and
// someone not logged in on the login page
export const adminGuard: CanMatchFn = async () => {
  const session = inject(Session);
  const router = inject(Router);
  if (!(await stillLoggedIn(session))) {
    return router.parseUrl('/login');
  }
  return session.isAdmin() || router.parseUrl('/');
};

// For the pages that belong to a customer, such as their own profile: the administrator has no such
// record and lands on the home page, someone not logged in on the login page
export const customerGuard: CanMatchFn = async () => {
  const session = inject(Session);
  const router = inject(Router);
  if (!(await stillLoggedIn(session))) {
    return router.parseUrl('/login');
  }
  return !session.isAdmin() || router.parseUrl('/');
};

// For the pages of someone not logged in: log in and register. Someone already logged in has nothing
// to do there and goes to the home page, so a second login, or a new account, can never be made on
// top of a live session
export const guestGuard: CanMatchFn = async () => {
  const router = inject(Router);
  return !(await stillLoggedIn(inject(Session))) || router.parseUrl('/');
};

// For the landing page at "/": it only answers yes or no, never a redirect. A "no" lets the router try
// the next route for "/", the shell, which sends a logged-in user to their accounts. guestGuard cannot
// be used here: it redirects to "/", which would loop
export const visitorGuard: CanMatchFn = async () => !(await stillLoggedIn(inject(Session)));
