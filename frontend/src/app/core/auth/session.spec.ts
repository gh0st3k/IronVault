import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { fakeJwt } from '../../../testing/fake-jwt';
import { Session } from './session';

describe('Session', () => {
  let session: Session;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    session = TestBed.inject(Session);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  async function logIn(roles: string[]): Promise<string> {
    const token = fakeJwt({ sub: '42', roles, exp: 1_900_000_000 });
    const login = session.login({ email: 'ana@example.com', password: 'a-long-password' });
    http
      .expectOne('/api/auth/login')
      .flush({ accessToken: token, tokenType: 'Bearer', expiresIn: 900 });
    await login;
    return token;
  }

  it('starts with nobody logged in', () => {
    expect(session.loggedIn()).toBe(false);
    expect(session.token()).toBeNull();
    expect(session.claims()).toBeNull();
  });

  it('posts the email and password to the login endpoint', () => {
    void session.login({ email: 'ana@example.com', password: 'a-long-password' }).catch(() => {});

    const request = http.expectOne('/api/auth/login');

    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({ email: 'ana@example.com', password: 'a-long-password' });
    request.flush(null, { status: 500, statusText: 'Server Error' });
  });

  it('stores the token and its claims after a successful login', async () => {
    const token = await logIn(['CUSTOMER']);

    expect(session.loggedIn()).toBe(true);
    expect(session.token()).toBe(token);
    expect(session.claims()).toEqual({ sub: '42', roles: ['CUSTOMER'], exp: 1_900_000_000 });
    expect(session.email()).toBe('ana@example.com');
    expect(session.isAdmin()).toBe(false);
  });

  it('recognises the administrator by the ADMIN role', async () => {
    await logIn(['ADMIN']);

    expect(session.isAdmin()).toBe(true);
  });

  it('stays logged out and passes the error on when the login fails', async () => {
    const login = session.login({ email: 'ana@example.com', password: 'wrong-password' });
    http
      .expectOne('/api/auth/login')
      .flush(
        { title: 'Authentication failed', status: 401, detail: 'Invalid email or password' },
        { status: 401, statusText: 'Unauthorized' },
      );

    await expect(login).rejects.toBeInstanceOf(HttpErrorResponse);
    expect(session.loggedIn()).toBe(false);
  });

  it.each([
    ['not a JWT at all', 'not-a-token'],
    ['a payload that is not base64', 'eyJhbGciOiJIUzI1NiJ9.%%%.signature'],
    ['a payload that is not JSON', `eyJhbGciOiJIUzI1NiJ9.${btoa('not json')}.signature`],
    ['no subject', fakeJwt({ roles: ['CUSTOMER'], exp: 1_900_000_000 })],
    ['no expiry', fakeJwt({ sub: '42', roles: ['CUSTOMER'] })],
    ['roles that are not a list', fakeJwt({ sub: '42', roles: 'CUSTOMER', exp: 1_900_000_000 })],
    ['roles that are not text', fakeJwt({ sub: '42', roles: [1], exp: 1_900_000_000 })],
  ])('refuses an access token with %s and stays logged out', async (_case, accessToken) => {
    const login = session.login({ email: 'ana@example.com', password: 'a-long-password' });
    http.expectOne('/api/auth/login').flush({ accessToken, tokenType: 'Bearer', expiresIn: 900 });

    await expect(login).rejects.toThrow('The access token is not a valid JWT.');
    expect(session.loggedIn()).toBe(false);
  });

  it('keeps the token in memory only, never in web storage or cookies', async () => {
    await logIn(['CUSTOMER']);

    expect(localStorage.length).toBe(0);
    expect(sessionStorage.length).toBe(0);
    expect(document.cookie).toBe('');
  });

  it('forgets the token and the claims on logout', async () => {
    await logIn(['CUSTOMER']);

    session.logout();

    expect(session.loggedIn()).toBe(false);
    expect(session.token()).toBeNull();
    expect(session.email()).toBeNull();
  });

  it('says why when the session ends on its own', async () => {
    await logIn(['CUSTOMER']);

    session.expire();

    expect(session.loggedIn()).toBe(false);
    expect(session.notice()).toBe('Your session has ended. Log in again.');
  });

  it('keeps a notice for the login page when the app sends the user there', () => {
    session.leaveNotice('Your account was created. Log in to continue.');

    expect(session.notice()).toBe('Your account was created. Log in to continue.');
    expect(session.loggedIn()).toBe(false);
  });

  it('drops that notice once the user logs in again', async () => {
    await logIn(['CUSTOMER']);
    session.expire();

    await logIn(['CUSTOMER']);

    expect(session.notice()).toBeNull();
  });

  it('knows when the token has passed its expiry time', async () => {
    await logIn(['CUSTOMER']);
    const expiry = 1_900_000_000 * 1000;

    expect(session.hasExpired(expiry - 1000)).toBe(false);
    expect(session.hasExpired(expiry)).toBe(true);
  });

  it('has nothing to expire while nobody is logged in', () => {
    expect(session.hasExpired()).toBe(false);
  });

  it('gives no notice when the user logs out on purpose', async () => {
    await logIn(['CUSTOMER']);

    session.logout();

    expect(session.notice()).toBeNull();
  });
});
