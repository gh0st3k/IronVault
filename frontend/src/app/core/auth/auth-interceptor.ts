import { HttpErrorResponse, HttpInterceptorFn, HttpStatusCode } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, throwError } from 'rxjs';
import { Session } from './session';

// Only relative /api/ paths go to our own backend (through the proxy in development). Any other
// address, even one with /api/ in it on another host, must never receive the token
function isApiRequest(url: string): boolean {
  return url.startsWith('/api/');
}

// Adds the access token to every call to the API, so pages and feature services never handle it.
// A 401 to a call that carried the token means the API no longer accepts it: the session ends here,
// once for the whole app. A 401 without a token, like a wrong password, is left to the page
export const authInterceptor: HttpInterceptorFn = (request, next) => {
  const session = inject(Session);
  const router = inject(Router);
  const token = session.token();
  if (!token || !isApiRequest(request.url)) {
    return next(request);
  }

  return next(request.clone({ setHeaders: { Authorization: `Bearer ${token}` } })).pipe(
    catchError((error: unknown) => {
      if (error instanceof HttpErrorResponse && error.status === HttpStatusCode.Unauthorized) {
        session.expire();
        void router.navigateByUrl('/login');
      }
      return throwError(() => error);
    }),
  );
};
