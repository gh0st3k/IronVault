import { HttpClient, HttpErrorResponse, HttpStatusCode } from '@angular/common/http';
import { computed, inject, Service, signal } from '@angular/core';
import { firstValueFrom, timeout } from 'rxjs';

// A refresh the API has not answered by then is given up and cancelled, as if it could not be
// reached: the app must not wait on it with a blank page, nor install its answer later
const REFRESH_TIMEOUT_MS = 5_000;

export interface Credentials {
  readonly email: string;
  readonly password: string;
}

// The answer of POST /api/auth/login (auth/dto/TokenResponse in the backend)
export interface TokenResponse {
  readonly accessToken: string;
  readonly tokenType: string;
  readonly expiresIn: number;
}

// The claims of the access token the web app uses: sub is the customer id, or "admin"; exp is in
// seconds since the epoch
export interface Claims {
  readonly sub: string;
  readonly roles: readonly string[];
  readonly exp: number;
}

interface LoggedIn {
  readonly token: string;
  readonly claims: Claims;
  // Known after a login; a session restored from the refresh cookie does not know it
  readonly email: string | null;
}

// Who is logged in. The token lives only in this signal, in memory: never in localStorage,
// sessionStorage or a cookie written by JavaScript, where any script on the page could read it.
// A reload therefore starts without it, and the HttpOnly refresh cookie brings it back
// (restore-session.ts)
@Service()
export class Session {
  private readonly http = inject(HttpClient);
  private readonly current = signal<LoggedIn | null>(null);
  private readonly noticeText = signal<string | null>(null);
  // The refresh on its way, shared by everyone who asks for one meanwhile
  private refreshing: Promise<boolean> | null = null;
  // Goes up whenever a session starts or ends here. A refresh answer that lands after that
  // belongs to a session that is over, and must not bring it back
  private generation = 0;

  // Why the user was sent back to the login page, if the session ended without them asking
  readonly notice = this.noticeText.asReadonly();
  readonly loggedIn = computed(() => this.current() !== null);
  readonly token = computed(() => this.current()?.token ?? null);
  readonly claims = computed(() => this.current()?.claims ?? null);
  readonly email = computed(() => this.current()?.email ?? null);
  readonly isAdmin = computed(() => this.claims()?.roles.includes('ADMIN') ?? false);

  // Rejects with the HttpErrorResponse of a failed login, so the page can show its problem detail
  async login(credentials: Credentials): Promise<void> {
    const response = await firstValueFrom(
      this.http.post<TokenResponse>('/api/auth/login', credentials),
    );
    this.generation++;
    this.start(response, credentials.email);
    this.noticeText.set(null);
  }

  // A new access token from the refresh cookie, which the browser sends by itself: JavaScript never
  // sees it. True when the session goes on; false when the API ends it, and then nothing changes
  // here, so each caller decides what an ended session means for it. When the API cannot be
  // reached or fails, nothing is known about the session: it stays, and the promise rejects with
  // that error. Calls made while a refresh is on its way share it: the API uses each refresh
  // cookie once, so a second request would be refused
  refresh(): Promise<boolean> {
    this.refreshing ??= this.requestRefresh().finally(() => (this.refreshing = null));
    return this.refreshing;
  }

  private async requestRefresh(): Promise<boolean> {
    const generation = this.generation;
    try {
      const response = await firstValueFrom(
        this.http.post<TokenResponse>('/api/auth/refresh', null).pipe(timeout(REFRESH_TIMEOUT_MS)),
      );
      if (generation !== this.generation) {
        return false;
      }
      // All tabs share the refresh cookie: after a login as someone else in another tab, it renews
      // that other user. For this tab the session is over then, and nothing runs as the new user.
      // A restore, with nobody logged in yet, takes whoever the cookie belongs to
      const current = this.current();
      if (current !== null && readClaims(response.accessToken).sub !== current.claims.sub) {
        return false;
      }
      // The token carries no email: a renewed session keeps the one it had, if any
      this.start(response, this.email());
      return true;
    } catch (error) {
      // Only a 401 says the session is over; a network error or a 5xx says nothing about it
      if (error instanceof HttpErrorResponse && error.status === HttpStatusCode.Unauthorized) {
        return false;
      }
      throw error;
    }
  }

  // A token to send again a request the API rejected with staleToken, or null when the session is
  // over. Rejects, like refresh, when the API cannot tell. When another request already renewed the
  // token, or the same user logged in again, the current token serves at once. A different user's
  // token never does: that request was not theirs
  async renew(staleToken: string): Promise<string | null> {
    const current = this.current();
    if (current === null) {
      return null;
    }
    if (current.token !== staleToken) {
      return current.claims.sub === readClaims(staleToken).sub ? current.token : null;
    }
    return (await this.refresh()) ? this.token() : null;
  }

  private start(response: TokenResponse, email: string | null): void {
    this.current.set({
      token: response.accessToken,
      claims: readClaims(response.accessToken),
      email,
    });
  }

  // The customer changed their email on the profile page: the session shows the new one from then on.
  // Nothing happens when nobody is logged in
  setEmail(email: string): void {
    this.current.update((current) => (current === null ? null : { ...current, email }));
  }

  // The token says when it stops being valid (exp, in seconds). Past that moment the API rejects it,
  // so the screens must stop treating the user as logged in too. now is a parameter for the tests
  hasExpired(now = Date.now()): boolean {
    const claims = this.claims();
    return claims !== null && claims.exp * 1000 <= now;
  }

  // The API revokes the refresh cookie and clears it; without that a reload would bring the session
  // back. The token is forgotten here even when the API cannot be reached: the user asked to leave.
  // The cookie may still be valid then, so the login page says what to do about it
  async logout(): Promise<void> {
    this.generation++;
    let notice: string | null = null;
    try {
      await firstValueFrom(this.http.post<void>('/api/auth/logout', null));
    } catch {
      notice = $localize`:@@session.logoutOffline:You are logged out here, but the server could not be reached. Close the browser on a shared computer.`;
    } finally {
      this.current.set(null);
      this.noticeText.set(notice);
    }
  }

  // A sentence for the login page, when the app sends the user there without them asking
  leaveNotice(text: string): void {
    this.noticeText.set(text);
  }

  // The API no longer accepts the token (expired, or the customer was closed): log out and tell the
  // login page why the user is back there
  expire(): void {
    this.generation++;
    this.current.set(null);
    this.noticeText.set($localize`:@@session.expired:Your session has ended. Log in again.`);
  }
}

// Reads the payload of the JWT to know who is logged in and with which roles. Only for the screen:
// the API checks the signature and the roles again on every request. A token without the three
// claims the app relies on is refused whole, so no screen ever runs on a half-read session
function readClaims(token: string): Claims {
  const json = decodePayload(token);
  const { sub, roles, exp } = json ?? {};
  if (
    typeof sub !== 'string' ||
    typeof exp !== 'number' ||
    !Number.isFinite(exp) ||
    !Array.isArray(roles) ||
    !roles.every((role) => typeof role === 'string')
  ) {
    throw new Error('The access token is not a valid JWT.');
  }
  return { sub, roles, exp };
}

// The middle part of header.payload.signature, as JSON in base64url. Undefined when the token does
// not have that shape, instead of the raw SyntaxError of atob or JSON.parse
function decodePayload(token: string): Record<string, unknown> | undefined {
  const parts = token.split('.');
  if (parts.length !== 3) {
    return undefined;
  }
  const base64 = parts[1].replace(/-/g, '+').replace(/_/g, '/');
  try {
    const json: unknown = JSON.parse(atob(base64.padEnd(Math.ceil(base64.length / 4) * 4, '=')));
    return typeof json === 'object' && json !== null ? (json as Record<string, unknown>) : undefined;
  } catch {
    return undefined;
  }
}
