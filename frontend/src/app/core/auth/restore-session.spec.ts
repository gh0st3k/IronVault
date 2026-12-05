import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApplicationInitStatus, Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { fakeJwt } from '../../../testing/fake-jwt';
import { authInterceptor } from './auth-interceptor';
import { guestGuard, loggedInGuard } from './guards';
import { provideSessionRestore } from './restore-session';
import { Session } from './session';

@Component({ template: '' })
class Blank {}

describe('provideSessionRestore', () => {
  let backend: HttpTestingController;

  // Starts the app as a reload does: the initializer runs before the first page opens
  async function startApp(
    answer: (refresh: ReturnType<HttpTestingController['expectOne']>) => void | Promise<void>,
  ) {
    TestBed.configureTestingModule({
      providers: [
        // The guards of the app with blank pages: what matters is what the guards see at the start
        provideRouter([
          { path: 'login', canMatch: [guestGuard], component: Blank },
          { path: '', canMatch: [loggedInGuard], children: [{ path: '**', component: Blank }] },
        ]),
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
        provideSessionRestore(),
      ],
    });
    backend = TestBed.inject(HttpTestingController);
    const started = TestBed.inject(ApplicationInitStatus).donePromise;
    const refresh = backend.expectOne('/api/auth/refresh');
    expect(refresh.request.method).toBe('POST');
    await answer(refresh);
    await started;
  }

  it('brings the session back from the refresh cookie, so a reload stays logged in', async () => {
    const token = fakeJwt({ sub: '42', roles: ['CUSTOMER'], exp: 1_900_000_000 });

    await startApp((refresh) =>
      refresh.flush({ accessToken: token, tokenType: 'Bearer', expiresIn: 900 }),
    );

    expect(TestBed.inject(Session).token()).toBe(token);
    await RouterTestingHarness.create('/accounts');
    expect(TestBed.inject(Router).url).toBe('/accounts');
  });

  it('starts logged out, with no error, when the API does not answer within 5 seconds', async () => {
    vi.useFakeTimers();
    try {
      await startApp(async (refresh) => {
        await vi.advanceTimersByTimeAsync(4_999);
        expect(refresh.cancelled).toBe(false);
        await vi.advanceTimersByTimeAsync(1);
        expect(refresh.cancelled).toBe(true);
      });
    } finally {
      vi.useRealTimers();
    }

    expect(TestBed.inject(Session).loggedIn()).toBe(false);
    expect(TestBed.inject(Session).notice()).toBeNull();
  });

  it('starts logged out, with no error, when the API cannot be reached', async () => {
    await startApp((refresh) => refresh.error(new ProgressEvent('error')));

    await RouterTestingHarness.create('/accounts');
    expect(TestBed.inject(Router).url).toBe('/login');
    expect(TestBed.inject(Session).notice()).toBeNull();
  });

  it('starts logged out on the login page, with no error, when there is no session to restore', async () => {
    await startApp((refresh) =>
      refresh.flush(
        { title: 'Session ended', status: 401, detail: 'Log in again' },
        { status: 401, statusText: 'Unauthorized' },
      ),
    );

    await RouterTestingHarness.create('/accounts');
    expect(TestBed.inject(Router).url).toBe('/login');
    // The notice is what the login page would show; a visitor who never logged in gets none
    expect(TestBed.inject(Session).loggedIn()).toBe(false);
    expect(TestBed.inject(Session).notice()).toBeNull();
  });
});
