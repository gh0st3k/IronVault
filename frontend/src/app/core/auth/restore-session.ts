import { EnvironmentProviders, inject, provideAppInitializer } from '@angular/core';
import { Session } from './session';

// A reload starts with no token in memory. Before the first page opens, the app asks for a new one
// with the refresh cookie, if the browser still holds one, so the guards already see the session.
// Without a session to restore the app simply starts logged out: that is no error to show
export function provideSessionRestore(): EnvironmentProviders {
  return provideAppInitializer(() => inject(Session).refresh());
}
