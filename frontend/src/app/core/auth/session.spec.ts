import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  provideHttpClientTesting,
  TestRequest,
} from '@angular/common/http/testing';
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

  it('takes a new email for the logged in user, keeping the token and the claims', async () => {
    const token = await logIn(['CUSTOMER']);

    session.setEmail('ana.new@example.com');

    expect(session.email()).toBe('ana.new@example.com');
    expect(session.token()).toBe(token);
    expect(session.claims()?.sub).toBe('42');
  });

  it('ignores a new email when nobody is logged in', () => {
    session.setEmail('ana.new@example.com');

    expect(session.loggedIn()).toBe(false);
    expect(session.email()).toBeNull();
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

  it('ends the session on the API, then forgets the token and the claims', async () => {
    await logIn(['CUSTOMER']);

    const loggedOut = session.logout();
    const request = http.expectOne('/api/auth/logout');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toBeNull();
    request.flush(null, { status: 204, statusText: 'No Content' });
    await loggedOut;

    expect(session.loggedIn()).toBe(false);
    expect(session.token()).toBeNull();
    expect(session.email()).toBeNull();
  });

  it.each([
    ['cannot be reached', (logout: TestRequest) => logout.error(new ProgressEvent('error'))],
    [
      'fails',
      (logout: TestRequest) =>
        logout.flush(
          { title: 'Internal Server Error', status: 500 },
          { status: 500, statusText: 'Internal Server Error' },
        ),
    ],
  ])(
    'forgets the token when the API %s to log out, and says the server may still hold the session',
    async (_why, answer) => {
      await logIn(['CUSTOMER']);

      const loggedOut = session.logout();
      answer(http.expectOne('/api/auth/logout'));

      await expect(loggedOut).resolves.toBeUndefined();
      expect(session.loggedIn()).toBe(false);
      expect(session.notice()).toBe(
        'You are logged out here, but the server could not be reached. ' +
          'Close the browser on a shared computer.',
      );
    },
  );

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

  describe('refresh', () => {
    const renewed = fakeJwt({ sub: '42', roles: ['CUSTOMER'], exp: 1_900_000_900 });

    it('asks for a new access token with the refresh cookie alone, and keeps it', async () => {
      const refreshed = session.refresh();

      const request = http.expectOne('/api/auth/refresh');
      expect(request.request.method).toBe('POST');
      expect(request.request.body).toBeNull();
      expect(request.request.headers.has('Authorization')).toBe(false);
      request.flush({ accessToken: renewed, tokenType: 'Bearer', expiresIn: 900 });

      await expect(refreshed).resolves.toBe(true);
      expect(session.token()).toBe(renewed);
      expect(session.claims()?.sub).toBe('42');
    });

    it('keeps the email of the session it renews', async () => {
      await logIn(['CUSTOMER']);

      const refreshed = session.refresh();
      http
        .expectOne('/api/auth/refresh')
        .flush({ accessToken: renewed, tokenType: 'Bearer', expiresIn: 900 });
      await refreshed;

      expect(session.token()).toBe(renewed);
      expect(session.email()).toBe('ana@example.com');
    });

    it('takes a token of another user as an ended session, and never installs it', async () => {
      // Another tab logged in as someone else and replaced the refresh cookie, which all tabs share
      const token = await logIn(['CUSTOMER']);
      const bruno = fakeJwt({ sub: '7', roles: ['CUSTOMER'], exp: 1_900_000_900 });

      const refreshed = session.refresh();
      http
        .expectOne('/api/auth/refresh')
        .flush({ accessToken: bruno, tokenType: 'Bearer', expiresIn: 900 });

      await expect(refreshed).resolves.toBe(false);
      expect(session.token()).toBe(token);
      expect(session.claims()?.sub).toBe('42');
    });

    it('answers false and changes nothing when the API ends the session', async () => {
      const refreshed = session.refresh();
      http
        .expectOne('/api/auth/refresh')
        .flush(
          { title: 'Session ended', status: 401, detail: 'Log in again' },
          { status: 401, statusText: 'Unauthorized' },
        );

      await expect(refreshed).resolves.toBe(false);
      expect(session.loggedIn()).toBe(false);
      expect(session.notice()).toBeNull();
    });

    it.each([
      ['cannot be reached', (refresh: TestRequest) => refresh.error(new ProgressEvent('error'))],
      [
        'fails',
        (refresh: TestRequest) =>
          refresh.flush(
            { title: 'Internal Server Error', status: 500 },
            { status: 500, statusText: 'Internal Server Error' },
          ),
      ],
    ])('keeps the session and passes the error on when the API %s', async (_why, answer) => {
      const token = await logIn(['CUSTOMER']);

      const refreshed = session.refresh();
      answer(http.expectOne('/api/auth/refresh'));

      await expect(refreshed).rejects.toBeInstanceOf(HttpErrorResponse);
      expect(session.token()).toBe(token);
      expect(session.notice()).toBeNull();
    });

    it('gives up on a refresh the API does not answer within 5 seconds, and keeps the session', async () => {
      const token = await logIn(['CUSTOMER']);
      vi.useFakeTimers();
      try {
        const refreshed = session.refresh();
        const refresh = http.expectOne('/api/auth/refresh');
        const outcome = expect(refreshed).rejects.toThrow();
        await vi.advanceTimersByTimeAsync(5_000);

        await outcome;
        expect(refresh.cancelled).toBe(true);
        expect(session.token()).toBe(token);
      } finally {
        vi.useRealTimers();
      }
    });

    it('never brings the session back with a refresh that lands after logout', async () => {
      await logIn(['CUSTOMER']);
      const refreshed = session.refresh();
      const refresh = http.expectOne('/api/auth/refresh');

      const loggedOut = session.logout();
      http.expectOne('/api/auth/logout').flush(null, { status: 204, statusText: 'No Content' });
      await loggedOut;
      refresh.flush({ accessToken: renewed, tokenType: 'Bearer', expiresIn: 900 });

      await expect(refreshed).resolves.toBe(false);
      expect(session.loggedIn()).toBe(false);
      expect(session.token()).toBeNull();
    });

    it('sends one request for calls made while a refresh is on its way', async () => {
      const first = session.refresh();
      const second = session.refresh();

      http
        .expectOne('/api/auth/refresh')
        .flush({ accessToken: renewed, tokenType: 'Bearer', expiresIn: 900 });

      await expect(Promise.all([first, second])).resolves.toEqual([true, true]);
    });

    it('asks again once the last refresh is over', async () => {
      const first = session.refresh();
      http
        .expectOne('/api/auth/refresh')
        .flush({ accessToken: renewed, tokenType: 'Bearer', expiresIn: 900 });
      await first;

      void session.refresh();

      http
        .expectOne('/api/auth/refresh')
        .flush({ accessToken: renewed, tokenType: 'Bearer', expiresIn: 900 });
    });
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

    const loggedOut = session.logout();
    http.expectOne('/api/auth/logout').flush(null, { status: 204, statusText: 'No Content' });
    await loggedOut;

    expect(session.notice()).toBeNull();
  });
});
