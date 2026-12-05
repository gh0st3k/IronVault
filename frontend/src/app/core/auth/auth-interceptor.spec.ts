import {
  HttpClient,
  HttpErrorResponse,
  provideHttpClient,
  withInterceptors,
} from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { fakeJwt } from '../../../testing/fake-jwt';
import { authInterceptor } from './auth-interceptor';
import { Session } from './session';

@Component({ template: '' })
class Blank {}

describe('authInterceptor', () => {
  const token = fakeJwt({ sub: '42', roles: ['CUSTOMER'], exp: 1_900_000_000 });
  let http: HttpClient;
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
        provideRouter([{ path: '**', component: Blank }]),
      ],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  async function logIn(): Promise<void> {
    const login = TestBed.inject(Session).login({ email: 'ana@example.com', password: 'a-long-password' });
    backend
      .expectOne('/api/auth/login')
      .flush({ accessToken: token, tokenType: 'Bearer', expiresIn: 900 });
    await login;
  }

  it('adds the bearer token to requests for the API', async () => {
    await logIn();

    http.get('/api/customers/42').subscribe();

    const request = backend.expectOne('/api/customers/42');
    expect(request.request.headers.get('Authorization')).toBe(`Bearer ${token}`);
    request.flush({});
  });

  it.each(['/favicon.ico', '/apidocs', 'https://example.com/api/customers/42'])(
    'never sends the token to %s, outside the API',
    async (url) => {
      await logIn();

      http.get(url).subscribe();

      const request = backend.expectOne(url);
      expect(request.request.headers.has('Authorization')).toBe(false);
      request.flush({});
    },
  );

  const renewed = fakeJwt({ sub: '42', roles: ['CUSTOMER'], exp: 1_900_000_900 });

  function refuse(request: ReturnType<HttpTestingController['expectOne']>): void {
    request.flush({ title: 'Unauthorized', status: 401 }, { status: 401, statusText: 'Unauthorized' });
  }

  function renew(): void {
    backend
      .expectOne('/api/auth/refresh')
      .flush({ accessToken: renewed, tokenType: 'Bearer', expiresIn: 900 });
  }

  // The refresh is a promise; a macrotask lets its answer reach the interceptor
  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
  }

  it('renews the token once when the API rejects it, and sends the request again with the new one', async () => {
    await logIn();
    let answer: unknown;

    http.get('/api/customers/42').subscribe((body) => (answer = body));
    refuse(backend.expectOne('/api/customers/42'));
    renew();
    await settle();
    const again = backend.expectOne('/api/customers/42');
    expect(again.request.headers.get('Authorization')).toBe(`Bearer ${renewed}`);
    again.flush({ id: 42 });

    expect(answer).toEqual({ id: 42 });
    expect(TestBed.inject(Session).token()).toBe(renewed);
  });

  it('renews once for requests the API rejects at the same time', async () => {
    await logIn();
    const answers: unknown[] = [];

    http.get('/api/customers/42').subscribe((body) => answers.push(body));
    http.get('/api/customers/42/accounts').subscribe((body) => answers.push(body));
    refuse(backend.expectOne('/api/customers/42'));
    refuse(backend.expectOne('/api/customers/42/accounts'));
    renew();
    await settle();
    backend.expectOne('/api/customers/42').flush({ id: 42 });
    backend.expectOne('/api/customers/42/accounts').flush([]);

    expect(answers).toEqual([{ id: 42 }, []]);
  });

  it('sends a late rejected request again with the token another request already renewed', async () => {
    await logIn();
    http.get('/api/customers/42').subscribe();
    http.get('/api/customers/42/accounts').subscribe();
    const late = backend.expectOne('/api/customers/42/accounts');
    refuse(backend.expectOne('/api/customers/42'));
    renew();
    await settle();
    backend.expectOne('/api/customers/42').flush({ id: 42 });

    refuse(late);
    await settle();

    backend.expectNone('/api/auth/refresh');
    const again = backend.expectOne('/api/customers/42/accounts');
    expect(again.request.headers.get('Authorization')).toBe(`Bearer ${renewed}`);
    again.flush([]);
  });

  it('keeps the session and gives the page the error when the token cannot be renewed for now', async () => {
    const harness = await RouterTestingHarness.create('/accounts');
    await logIn();
    let failure: unknown;

    http.get('/api/customers/42').subscribe({ error: (error) => (failure = error) });
    refuse(backend.expectOne('/api/customers/42'));
    backend.expectOne('/api/auth/refresh').error(new ProgressEvent('error'));
    await settle();
    await harness.fixture.whenStable();

    expect(TestBed.inject(Session).token()).toBe(token);
    expect(TestBed.inject(Session).notice()).toBeNull();
    expect(TestBed.inject(Router).url).toBe('/accounts');
    expect(failure).toBeInstanceOf(HttpErrorResponse);
    expect((failure as HttpErrorResponse).status).toBe(0);
  });

  it('ends the session, and never sends the request as someone else, when the cookie now belongs to another user', async () => {
    const harness = await RouterTestingHarness.create('/accounts');
    await logIn();
    let failure: unknown;

    http.get('/api/customers/42').subscribe({ error: (error) => (failure = error) });
    refuse(backend.expectOne('/api/customers/42'));
    backend.expectOne('/api/auth/refresh').flush({
      accessToken: fakeJwt({ sub: '7', roles: ['CUSTOMER'], exp: 1_900_000_900 }),
      tokenType: 'Bearer',
      expiresIn: 900,
    });
    await settle();
    await harness.fixture.whenStable();

    backend.expectNone('/api/customers/42');
    const session = TestBed.inject(Session);
    expect(session.loggedIn()).toBe(false);
    expect(session.notice()).toBe('Your session has ended. Log in again.');
    expect(TestBed.inject(Router).url).toContain('/login');
    expect((failure as HttpErrorResponse).status).toBe(401);
  });

  it('ends the session when the API rejects even the renewed token', async () => {
    const harness = await RouterTestingHarness.create('/accounts');
    await logIn();
    let failure: unknown;

    http.get('/api/customers/42').subscribe({ error: (error) => (failure = error) });
    refuse(backend.expectOne('/api/customers/42'));
    renew();
    await settle();
    refuse(backend.expectOne('/api/customers/42'));
    await harness.fixture.whenStable();

    expect(TestBed.inject(Session).loggedIn()).toBe(false);
    expect(TestBed.inject(Router).url).toContain('/login');
    expect(failure).toBeInstanceOf(HttpErrorResponse);
  });

  it('ends the session and goes to the login page, ready to come back, when the session cannot be renewed', async () => {
    const harness = await RouterTestingHarness.create('/cards?status=ACTIVE');
    await logIn();
    let failure: unknown;

    http.get('/api/customers/42').subscribe({ error: (error) => (failure = error) });
    refuse(backend.expectOne('/api/customers/42'));
    backend
      .expectOne('/api/auth/refresh')
      .flush(
        { title: 'Session ended', status: 401, detail: 'Log in again' },
        { status: 401, statusText: 'Unauthorized' },
      );
    await settle();
    await harness.fixture.whenStable();

    const session = TestBed.inject(Session);
    expect(session.loggedIn()).toBe(false);
    expect(session.notice()).toBe('Your session has ended. Log in again.');
    const router = TestBed.inject(Router);
    const landing = router.parseUrl(router.url);
    expect(landing.root.children['primary'].toString()).toBe('login');
    expect(landing.queryParams).toEqual({ returnUrl: '/cards?status=ACTIVE' });
    expect(failure).toBeInstanceOf(HttpErrorResponse);
  });

  it('keeps a newer session when an old request comes back rejected', async () => {
    const harness = await RouterTestingHarness.create('/accounts');
    await logIn();
    http.get('/api/customers/42').subscribe({ error: () => {} });
    const staleRequest = backend.expectOne('/api/customers/42');

    const session = TestBed.inject(Session);
    const newer = fakeJwt({ sub: '7', roles: ['CUSTOMER'], exp: 1_900_000_000 });
    const login = session.login({ email: 'luis@example.com', password: 'a-long-password' });
    backend
      .expectOne('/api/auth/login')
      .flush({ accessToken: newer, tokenType: 'Bearer', expiresIn: 900 });
    await login;
    staleRequest.flush(
      { title: 'Unauthorized', status: 401 },
      { status: 401, statusText: 'Unauthorized' },
    );
    await harness.fixture.whenStable();

    expect(session.token()).toBe(newer);
    expect(session.notice()).toBeNull();
    expect(TestBed.inject(Router).url).toBe('/accounts');
  });

  it('leaves a failed login to the login page itself', async () => {
    const harness = await RouterTestingHarness.create('/login');
    const login = TestBed.inject(Session).login({ email: 'ana@example.com', password: 'wrong' });

    backend
      .expectOne('/api/auth/login')
      .flush(
        { title: 'Authentication failed', status: 401, detail: 'Invalid email or password' },
        { status: 401, statusText: 'Unauthorized' },
      );
    await expect(login).rejects.toBeInstanceOf(HttpErrorResponse);
    await harness.fixture.whenStable();

    expect(TestBed.inject(Session).notice()).toBeNull();
  });

  it('never sends the token with a login, nor ends the session when that login fails', async () => {
    await logIn();
    const harness = await RouterTestingHarness.create('/login');
    const session = TestBed.inject(Session);

    const login = session.login({ email: 'ana@example.com', password: 'wrong' });
    const request = backend.expectOne('/api/auth/login');
    expect(request.request.headers.has('Authorization')).toBe(false);
    request.flush(
      { title: 'Authentication failed', status: 401, detail: 'Invalid email or password' },
      { status: 401, statusText: 'Unauthorized' },
    );
    await expect(login).rejects.toBeInstanceOf(HttpErrorResponse);
    await harness.fixture.whenStable();

    expect(session.loggedIn()).toBe(true);
    expect(session.notice()).toBeNull();
  });

  it.each(['/api/auth/refresh', '/api/auth/logout'])(
    'never sends the token to %s, which works with the refresh cookie alone',
    async (url) => {
      await logIn();

      http.post(url, null).subscribe();

      const request = backend.expectOne(url);
      expect(request.request.headers.has('Authorization')).toBe(false);
      request.flush(null);
    },
  );

  it('sends no token while nobody is logged in', () => {
    http.get('/api/customers/42').subscribe({ error: () => {} });

    const request = backend.expectOne('/api/customers/42');
    expect(request.request.headers.has('Authorization')).toBe(false);
    request.flush({});
  });
});
