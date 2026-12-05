import { HttpErrorResponse, HttpInterceptorFn, HttpStatusCode } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, throwError } from 'rxjs';
import { Session } from './session';

// Login, refresh and logout never carry the access token: they work with the password or the refresh
// cookie, and the API ignores the header there. Their 401 is no ended session either: a wrong password
// is the login page's to show, and a refused refresh is handled by whoever asked for it
const AUTH_PATH = '/api/auth/';

// Only relative /api/ paths go to our own backend (through the proxy in development). Any other
// address, even one with /api/ in it on another host, must never receive the token
function needsToken(url: string): boolean {
  return url.startsWith('/api/') && !url.startsWith(AUTH_PATH);
}

// Adds the access token to every call to the API, so pages and feature services never handle it.
// A 401 to a call that carried the token means the API no longer accepts it: the session ends here,
// once for the whole app. A 401 without a token, like a wrong password, is left to the page.
// The 401 only ends the session that sent the request: an answer that arrives after someone logged
// in again belongs to the old token and must not throw out the new one
export const authInterceptor: HttpInterceptorFn = (request, next) => {
  const session = inject(Session);
  const router = inject(Router);
  const token = session.token();
  if (!token || !needsToken(request.url)) {
    return next(request);
  }

  return next(request.clone({ setHeaders: { Authorization: `Bearer ${token}` } })).pipe(
    catchError((error: unknown) => {
      const rejected =
        error instanceof HttpErrorResponse && error.status === HttpStatusCode.Unauthorized;
      if (rejected && session.token() === token) {
        session.expire();
        // The login page brings the user back here once they log in again
        void router.navigate(['/login'], { queryParams: { returnUrl: router.url } });
      }
      return throwError(() => error);
    }),
  );
};
