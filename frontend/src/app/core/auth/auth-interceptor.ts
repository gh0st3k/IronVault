import {
  HttpErrorResponse,
  HttpInterceptorFn,
  HttpRequest,
  HttpStatusCode,
} from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, from, switchMap, throwError } from 'rxjs';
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
// The access token is short-lived: when the API rejects it, the interceptor renews it once with the
// refresh cookie and sends the request again, so the page never notices. Requests rejected at the
// same time share that one renewal. Only when the API refuses to renew the session, or rejects even
// the renewed token, does the session end here, once for the whole app. When the API cannot be
// reached to renew it, the session stays and the page gets that error. A 401 without a token, like
// a wrong password, is left to the page. A 401 only ends the session that sent the request: an
// answer that arrives after someone logged in again must not throw out the new session
export const authInterceptor: HttpInterceptorFn = (request, next) => {
  const session = inject(Session);
  const router = inject(Router);
  const token = session.token();
  if (!token || !needsToken(request.url)) {
    return next(request);
  }

  const endSession = (rejectedToken: string): void => {
    if (session.token() === rejectedToken) {
      session.expire();
      // The login page brings the user back here once they log in again
      void router.navigate(['/login'], { queryParams: { returnUrl: router.url } });
    }
  };

  return next(withToken(request, token)).pipe(
    catchError((error: unknown) => {
      if (!isUnauthorized(error)) {
        return throwError(() => error);
      }
      return from(session.renew(token)).pipe(
        switchMap((renewed) => {
          if (renewed === null) {
            endSession(token);
            return throwError(() => error);
          }
          return next(withToken(request, renewed)).pipe(
            catchError((again: unknown) => {
              if (isUnauthorized(again)) {
                endSession(renewed);
              }
              return throwError(() => again);
            }),
          );
        }),
      );
    }),
  );
};

function withToken(request: HttpRequest<unknown>, token: string): HttpRequest<unknown> {
  return request.clone({ setHeaders: { Authorization: `Bearer ${token}` } });
}

function isUnauthorized(error: unknown): boolean {
  return error instanceof HttpErrorResponse && error.status === HttpStatusCode.Unauthorized;
}
