import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { fakeJwt } from '../../../testing/fake-jwt';
import { authInterceptor } from './auth-interceptor';
import { Session } from './session';

describe('authInterceptor', () => {
  const token = fakeJwt({ sub: '42', roles: ['CUSTOMER'], exp: 1_900_000_000 });
  let http: HttpClient;
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
        provideRouter([]),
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

  it('sends no token while nobody is logged in', () => {
    http.get('/api/customers/42').subscribe({ error: () => {} });

    const request = backend.expectOne('/api/customers/42');
    expect(request.request.headers.has('Authorization')).toBe(false);
    request.flush({});
  });
});
