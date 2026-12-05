import { inject } from '@angular/core';
import { CanMatchFn, Router } from '@angular/router';
import { Session } from './session';

// canMatch instead of canActivate: while nobody is logged in the protected routes do not even match,
// so their lazy code is not downloaded. The guards only shape the screens; the API checks the token
// and the role again on every request

export const loggedInGuard: CanMatchFn = () =>
  inject(Session).loggedIn() || inject(Router).parseUrl('/login');
