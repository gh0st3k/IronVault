import { HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { Session } from './session';

// Only relative /api/ paths go to our own backend (through the proxy in development). Any other
// address, even one with /api/ in it on another host, must never receive the token
function isApiRequest(url: string): boolean {
  return url.startsWith('/api/');
}

// Adds the access token to every call to the API, so pages and feature services never handle it
export const authInterceptor: HttpInterceptorFn = (request, next) => {
  const token = inject(Session).token();
  if (!token || !isApiRequest(request.url)) {
    return next(request);
  }
  return next(request.clone({ setHeaders: { Authorization: `Bearer ${token}` } }));
};
