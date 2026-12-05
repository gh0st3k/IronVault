import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Session } from '../app/core/auth/session';
import { fakeJwt } from './fake-jwt';

// For tests only: logs in through the real session, answering the login request with a token that
// carries the given roles. Needs provideHttpClient() and provideHttpClientTesting() in the TestBed
export async function logInAs(
  roles: readonly string[],
  email = 'ana@example.com',
): Promise<void> {
  const token = fakeJwt({ sub: roles.includes('ADMIN') ? 'admin' : '42', roles, exp: 1_900_000_000 });
  const login = TestBed.inject(Session).login({ email, password: 'a-long-password' });
  TestBed.inject(HttpTestingController)
    .expectOne('/api/auth/login')
    .flush({ accessToken: token, tokenType: 'Bearer', expiresIn: 900 });
  await login;
}
