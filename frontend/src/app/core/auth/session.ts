import { HttpClient } from '@angular/common/http';
import { computed, inject, Service, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';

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
  readonly email: string;
}

// Who is logged in. The token lives only in this signal, in memory: never in localStorage,
// sessionStorage or a cookie written by JavaScript, where any script on the page could read it.
// A reload therefore logs the user out, until refresh tokens restore the session from an httpOnly cookie
@Service()
export class Session {
  private readonly http = inject(HttpClient);
  private readonly current = signal<LoggedIn | null>(null);
  private readonly noticeText = signal<string | null>(null);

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
    this.current.set({
      token: response.accessToken,
      claims: readClaims(response.accessToken),
      email: credentials.email,
    });
    this.noticeText.set(null);
  }

  // The token says when it stops being valid (exp, in seconds). Past that moment the API rejects it,
  // so the screens must stop treating the user as logged in too. now is a parameter for the tests
  hasExpired(now = Date.now()): boolean {
    const claims = this.claims();
    return claims !== null && claims.exp * 1000 <= now;
  }

  logout(): void {
    this.current.set(null);
    this.noticeText.set(null);
  }

  // A sentence for the login page, when the app sends the user there without them asking
  leaveNotice(text: string): void {
    this.noticeText.set(text);
  }

  // The API no longer accepts the token (expired, or the customer was closed): log out and tell the
  // login page why the user is back there
  expire(): void {
    this.current.set(null);
    this.noticeText.set('Your session has ended. Log in again.');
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
