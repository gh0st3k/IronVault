import { effect, inject, untracked } from '@angular/core';
import { Notifications } from './notifications';

// For a page that shows accounts: calls reload when a new notification names one of the IBANs the
// page shows, on either side of the transfer, so the balance and the movements are read again from
// the API instead of being worked out in the browser. Call it where inject() works, such as a field
// initializer. A notification that was already there when the page opened is not news for it
export function reloadOnTransfer(ibans: () => readonly string[], reload: () => void): void {
  const notifications = inject(Notifications);
  let seen = untracked(() => notifications.last()?.id);
  effect(() => {
    const last = notifications.last();
    if (last === undefined || last.id === seen) {
      return;
    }
    seen = last.id;
    untracked(() => {
      const shown = ibans();
      if (shown.includes(last.ownIban) || shown.includes(last.otherIban)) {
        reload();
      }
    });
  });
}
