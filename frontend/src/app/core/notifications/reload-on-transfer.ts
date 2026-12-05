import { effect, inject, untracked } from '@angular/core';
import { Notifications } from './notifications';

// For a page that shows accounts: calls reload when a new notification names one of the IBANs the
// page shows, on either side of the transfer, so the balance and the movements are read again from
// the API instead of being worked out in the browser. Call it where inject() works, such as a field
// initializer. A notification that was already there when the page opened is not news for it. Several
// can arrive before the page looks, so it checks every one newer than the last it saw, not only the
// newest, and reloads once for all of them
export function reloadOnTransfer(ibans: () => readonly string[], reload: () => void): void {
  const notifications = inject(Notifications);
  let seen = untracked(() => notifications.items()[0]?.id ?? 0);
  effect(() => {
    const fresh = notifications.items().filter((notice) => notice.id > seen);
    if (fresh.length === 0) {
      return;
    }
    seen = Math.max(...fresh.map((notice) => notice.id));
    untracked(() => {
      const shown = ibans();
      if (fresh.some((notice) => shown.includes(notice.ownIban) || shown.includes(notice.otherIban))) {
        reload();
      }
    });
  });
}
