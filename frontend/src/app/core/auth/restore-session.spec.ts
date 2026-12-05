import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApplicationInitStatus } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { fakeJwt } from '../../../testing/fake-jwt';
import { routes } from '../../app.routes';
import { authInterceptor } from './auth-interceptor';
import { provideSessionRestore } from './restore-session';
import { Session } from './session';

describe('provideSessionRestore', () => {
  let backend: HttpTestingController;

  // Starts the app as a reload does: the initializer runs before the first page opens
  async function startApp(answer: (refresh: ReturnType<HttpTestingController['expectOne']>) => void) {
    TestBed.configureTestingModule({
      providers: [
        provideRouter(routes),
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
        provideSessionRestore(),
      ],
    });
    backend = TestBed.inject(HttpTestingController);
    const started = TestBed.inject(ApplicationInitStatus).donePromise;
    const refresh = backend.expectOne('/api/auth/refresh');
    expect(refresh.request.method).toBe('POST');
    answer(refresh);
    await started;
  }

  it('brings the session back from the refresh cookie, so a reload stays logged in', async () => {
    const token = fakeJwt({ sub: '42', roles: ['CUSTOMER'], exp: 1_900_000_000 });

    await startApp((refresh) =>
      refresh.flush({ accessToken: token, tokenType: 'Bearer', expiresIn: 900 }),
    );

    expect(TestBed.inject(Session).token()).toBe(token);
    const harness = await RouterTestingHarness.create('/');
    expect(TestBed.inject(Router).url).toBe('/accounts');
    expect(harness.fixture.nativeElement.querySelector('h1')?.textContent?.trim()).toBe('Accounts');
  });

  it('starts logged out on the login page, with no error, when there is no session to restore', async () => {
    await startApp((refresh) =>
      refresh.flush(
        { title: 'Session ended', status: 401, detail: 'Log in again' },
        { status: 401, statusText: 'Unauthorized' },
      ),
    );

    const harness = await RouterTestingHarness.create('/');
    expect(TestBed.inject(Router).url).toBe('/login');
    expect(TestBed.inject(Session).notice()).toBeNull();
    const page: HTMLElement = harness.fixture.nativeElement;
    expect(page.querySelector('[role="alert"], [role="status"]')).toBeNull();
  });
});
