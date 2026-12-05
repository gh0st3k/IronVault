import { EnvironmentProviders, inject, provideAppInitializer } from '@angular/core';
import { Session } from './session';

// A reload starts with no token in memory. Before the first page opens, the app asks for a new one
// with the refresh cookie, if the browser still holds one, so the guards already see the session.
// Without a session to restore the app simply starts logged out: that is no error to show. When the
// API cannot be reached, or does not answer within the refresh timeout, it starts logged out too; an
// initializer that rejects would stop the app
export function provideSessionRestore(): EnvironmentProviders {
  return provideAppInitializer(() => inject(Session).refresh().catch(() => false));
}
