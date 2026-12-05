import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { logInAs } from '../../../testing/log-in';
import { adminGuard, loggedInGuard } from './guards';

@Component({ template: '' })
class Blank {}

describe('guards', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'login', component: Blank },
          { path: 'admin', canMatch: [adminGuard], component: Blank },
          { path: '', canMatch: [loggedInGuard], children: [{ path: '**', component: Blank }] },
        ]),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
  });

  async function landingOf(url: string): Promise<string> {
    await RouterTestingHarness.create(url);
    return TestBed.inject(Router).url;
  }

  describe('loggedInGuard', () => {
    it('sends an anonymous user to the login page', async () => {
      expect(await landingOf('/accounts')).toBe('/login');
    });

    it('lets a logged-in user in', async () => {
      await logInAs(['CUSTOMER']);

      expect(await landingOf('/accounts')).toBe('/accounts');
    });
  });

  describe('adminGuard', () => {
    it('lets the administrator in', async () => {
      await logInAs(['ADMIN']);

      expect(await landingOf('/admin')).toBe('/admin');
    });

    it('sends a customer back to the home page', async () => {
      await logInAs(['CUSTOMER']);

      expect(await landingOf('/admin')).toBe('/');
    });

    it('sends an anonymous user to the login page', async () => {
      expect(await landingOf('/admin')).toBe('/login');
    });
  });
});
