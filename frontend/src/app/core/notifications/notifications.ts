import {
  computed,
  effect,
  inject,
  InjectionToken,
  LOCALE_ID,
  Service,
  signal,
  untracked,
} from '@angular/core';
import { MatSnackBar } from '@angular/material/snack-bar';
import { formatIban } from '../../shared/iban-pipe';
import { formatMoney } from '../../shared/money';
import { Session } from '../auth/session';
import { parseSse, SSE_START, SseEvent } from './sse-parser';

const STREAM_URL = '/api/notifications/stream';
const KEPT = 20;
// The waits before connecting again after the stream ends or fails; the last one repeats
const RECONNECT_DELAYS = [1_000, 2_000, 5_000, 10_000, 30_000];
// A stream silent for this long is given up on: the heartbeat comes every 20 seconds
const SILENCE_MS = 45_000;
// How long a stream must stay up for the waits to start again from the first
const STABLE_MS = 30_000;

// fetch and the wait between two attempts are injected so that the tests can drive the stream: they
// are the two things a test cannot get from the real browser without real time and a real server
export const NOTIFICATION_FETCH = new InjectionToken<typeof fetch>('NOTIFICATION_FETCH', {
  providedIn: 'root',
  factory: () => globalThis.fetch.bind(globalThis),
});

// Waits that the attempt can cut short. WAIT is the pause before connecting again and resolves either
// way; TIMER says whether the time went by (true) or the attempt ended first (false)
function sleep(ms: number, signal: AbortSignal): Promise<boolean> {
  return new Promise<boolean>((resolve) => {
    const finish = (elapsed: boolean) => {
      clearTimeout(timer);
      signal.removeEventListener('abort', onAbort);
      resolve(elapsed);
    };
    const onAbort = () => finish(false);
    const timer = setTimeout(() => finish(true), ms);
    signal.addEventListener('abort', onAbort);
  });
}

export const NOTIFICATION_WAIT = new InjectionToken<(ms: number, signal: AbortSignal) => Promise<void>>(
  'NOTIFICATION_WAIT',
  { providedIn: 'root', factory: () => async (ms, signal) => void (await sleep(ms, signal)) },
);

export const NOTIFICATION_TIMER = new InjectionToken<
  (ms: number, signal: AbortSignal) => Promise<boolean>
>('NOTIFICATION_TIMER', { providedIn: 'root', factory: () => sleep });

// A transfer that touched one of the customer's accounts, as the stream announces it. ownIban is the
// customer's account and otherIban the one on the other side
export interface TransferNotice {
  readonly id: number;
  readonly direction: 'received' | 'sent';
  readonly transferId: number;
  readonly ownIban: string;
  readonly otherIban: string;
  readonly amount: number;
  readonly currency: string;
  readonly completedAt: string;
}

// The data of transfer-received and transfer-sent (the TransferCompleted event of the backend)
interface TransferData {
  readonly transferId: number;
  readonly fromIban: string;
  readonly toIban: string;
  readonly amount: number;
  readonly currency: string;
  readonly completedAt: string;
}

// The data of an event as a transfer, or undefined when it is not JSON or lacks what the screens need.
// What comes over the wire is checked before it is trusted: a bad event is ignored, never an error
function parseTransfer(text: string): TransferData | undefined {
  let json: unknown;
  try {
    json = JSON.parse(text);
  } catch {
    return undefined;
  }
  if (typeof json !== 'object' || json === null) {
    return undefined;
  }
  const { fromIban, toIban, currency, amount } = json as Record<string, unknown>;
  if (
    typeof fromIban !== 'string' ||
    typeof toIban !== 'string' ||
    typeof currency !== 'string' ||
    typeof amount !== 'number' ||
    !Number.isFinite(amount)
  ) {
    return undefined;
  }
  return json as TransferData;
}

// The live notifications of the logged-in customer: one Server-Sent Events stream from
// /api/notifications/stream, open while a CUSTOMER session exists. The list lives in memory only, and
// only for this browser session: logging out or switching user empties it
@Service()
export class Notifications {
  private readonly session = inject(Session);
  private readonly snackBar = inject(MatSnackBar);
  private readonly locale = inject(LOCALE_ID);
  private readonly connect = inject(NOTIFICATION_FETCH);
  private readonly wait = inject(NOTIFICATION_WAIT);
  private readonly timer = inject(NOTIFICATION_TIMER);

  private readonly list = signal<readonly TransferNotice[]>([]);
  private readonly unreadCount = signal(0);
  private readonly resyncCount = signal(0);
  private sequence = 0;

  // The newest first, at most the last 20
  readonly items = this.list.asReadonly();
  // How many received transfers the customer has not seen yet; sent ones are their own doing
  readonly unread = this.unreadCount.asReadonly();
  // Goes up each time the stream is back after a gap. The server closes it whenever the access token
  // expires, and transfers made meanwhile are not sent again: the pages that show accounts read their
  // data again. The list of the bell does not fill the gap
  readonly resync = this.resyncCount.asReadonly();

  // Who the stream runs for. The access token changes every few minutes; the stream must not restart
  // for that, only when the user is another one or nobody
  private readonly customerId = computed(() => {
    const claims = this.session.claims();
    return claims?.roles.includes('CUSTOMER') ? claims.sub : null;
  });

  constructor() {
    effect((onCleanup) => {
      if (this.customerId() === null) {
        return;
      }
      const controller = new AbortController();
      onCleanup(() => {
        controller.abort();
        this.list.set([]);
        this.unreadCount.set(0);
      });
      void untracked(() => this.run(controller.signal));
    });
  }

  markAllRead(): void {
    this.unreadCount.set(0);
  }

  // Connects, reads until the stream ends or breaks, waits and connects again, until the signal says
  // the session is over. Every attempt takes the token the session has at that moment
  private async run(signal: AbortSignal): Promise<void> {
    let failures = 0;
    let renewed = false;
    let connectedBefore = false;
    while (!signal.aborted) {
      // One controller for each attempt: whatever ends it, the connection is let go of, and ending the
      // session ends it too
      const attempt = new AbortController();
      const endAttempt = () => attempt.abort();
      signal.addEventListener('abort', endAttempt, { once: true });
      try {
        const token = await this.freshToken();
        if (token === null || signal.aborted) {
          return;
        }
        const response = await this.connect(STREAM_URL, {
          headers: { Authorization: `Bearer ${token}`, Accept: 'text/event-stream' },
          signal: attempt.signal,
        });
        if (response.ok) {
          renewed = false;
          // A stream that stays up this long was a good one, and the next failure starts the waits
          // again. One that ends sooner counts as a failure: with more than five tabs the server
          // drops the oldest stream, and waiting longer each time ends that loop
          const onConnected = () => {
            if (connectedBefore) {
              this.resyncCount.update((count) => count + 1);
            }
            connectedBefore = true;
            void this.timer(STABLE_MS, attempt.signal).then((elapsed) => {
              if (elapsed) {
                failures = 0;
              }
            });
          };
          await this.read(response, attempt, onConnected);
        } else {
          void response.body?.cancel().catch(() => undefined);
          if (response.status === 403) {
            return;
          }
          // The access token is short-lived: renew it once and connect again at once. When even the
          // renewed one is refused, wait like for any failure: a later renewal, or the interceptor on
          // the next request, decides what happens to the session
          if (response.status === 401 && !renewed) {
            if ((await this.session.renew(token)) === null) {
              return;
            }
            renewed = true;
            continue;
          }
        }
      } catch {
        // The connection broke, or the token could not be renewed just now: try again below
      } finally {
        signal.removeEventListener('abort', endAttempt);
        attempt.abort();
      }
      if (signal.aborted) {
        return;
      }
      await this.wait(RECONNECT_DELAYS[Math.min(failures, RECONNECT_DELAYS.length - 1)], signal);
      failures++;
    }
  }

  // The token to connect with: the session's own, renewed first when its time is up. Null when the
  // API says the session is over; a renewal that cannot be asked throws and is tried again later
  private async freshToken(): Promise<string | null> {
    if (this.session.hasExpired() && !(await this.session.refresh())) {
      return null;
    }
    return this.session.token();
  }

  // Reads the body until it ends. The server sends a heartbeat every 20 seconds, so a stream that is
  // silent for much longer is dead even if nobody told us (the computer slept, the Wi-Fi dropped):
  // the attempt is ended and the loop connects again. Every chunk, a comment included, starts the
  // count again
  private async read(
    response: Response,
    attempt: AbortController,
    onConnected: () => void,
  ): Promise<void> {
    const reader = response.body?.getReader();
    if (!reader) {
      return;
    }
    const decoder = new TextDecoder();
    let state = SSE_START;
    let watchdog = new AbortController();
    const watch = () => {
      watchdog.abort();
      const current = (watchdog = new AbortController());
      void this.timer(SILENCE_MS, current.signal).then((elapsed) => {
        if (elapsed) {
          attempt.abort();
        }
      });
    };
    watch();
    try {
      for (;;) {
        const { done, value } = await reader.read();
        if (done) {
          return;
        }
        watch();
        const parsed = parseSse(state, decoder.decode(value, { stream: true }));
        state = parsed.state;
        for (const event of parsed.events) {
          if (!attempt.signal.aborted) {
            this.handle(event, onConnected);
          }
        }
      }
    } finally {
      watchdog.abort();
      void reader.cancel().catch(() => undefined);
    }
  }

  private handle(event: SseEvent, onConnected: () => void): void {
    if (event.event === 'connected') {
      onConnected();
      return;
    }
    if (event.event !== 'transfer-received' && event.event !== 'transfer-sent') {
      return;
    }
    const data = parseTransfer(event.data);
    if (data === undefined) {
      return;
    }
    const received = event.event === 'transfer-received';
    const notice: TransferNotice = {
      id: ++this.sequence,
      direction: received ? 'received' : 'sent',
      transferId: data.transferId,
      ownIban: received ? data.toIban : data.fromIban,
      otherIban: received ? data.fromIban : data.toIban,
      amount: data.amount,
      currency: data.currency,
      completedAt: data.completedAt,
    };
    this.list.update((list) => [notice, ...list].slice(0, KEPT));
    if (received) {
      this.unreadCount.update((count) => count + 1);
      const money = formatMoney(notice.amount, notice.currency, this.locale);
      this.snackBar.open(
        $localize`:@@notice.received:${money}:amount: received from ${formatIban(notice.otherIban)}:iban:`,
        $localize`:@@action.dismiss:Dismiss`,
        { duration: 8000 },
      );
    }
  }
}
