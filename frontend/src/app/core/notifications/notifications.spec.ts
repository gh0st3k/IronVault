import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatSnackBar } from '@angular/material/snack-bar';
import { eventually, FakeStreams, FakeTimers } from '../../../testing/fake-stream';
import { logInAs } from '../../../testing/log-in';
import { fakeJwt } from '../../../testing/fake-jwt';
import { Session } from '../auth/session';
import {
  Notifications,
  NOTIFICATION_FETCH,
  NOTIFICATION_TIMER,
  NOTIFICATION_WAIT,
} from './notifications';

const OWN = 'ES8099990001450000000001';
const FRIEND = 'ES5399990001450000000002';

function transfer(kind: 'received' | 'sent', overrides: Record<string, unknown> = {}): string {
  const data = {
    transferId: 31,
    fromIban: kind === 'received' ? FRIEND : OWN,
    toIban: kind === 'received' ? OWN : FRIEND,
    amount: 25,
    currency: 'EUR',
    completedAt: '2026-12-05T10:00:00Z',
    ...overrides,
  };
  return `event: transfer-${kind}\ndata: ${JSON.stringify(data)}\n\n`;
}

describe('Notifications', () => {
  let streams: FakeStreams;
  let timers: FakeTimers;
  let service: Notifications;
  let snackBar: MatSnackBar;
  let open: ReturnType<typeof vi.spyOn>;
  // The waits the service asked for before trying again, in milliseconds
  let delays: number[];

  beforeEach(() => {
    streams = new FakeStreams();
    timers = new FakeTimers();
    delays = [];
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        { provide: NOTIFICATION_FETCH, useValue: streams.fetch },
        { provide: NOTIFICATION_TIMER, useValue: timers.after },
        {
          provide: NOTIFICATION_WAIT,
          useValue: (ms: number) => {
            delays.push(ms);
            return Promise.resolve();
          },
        },
      ],
    });
    snackBar = TestBed.inject(MatSnackBar);
    open = vi.spyOn(snackBar, 'open').mockImplementation(() => undefined as never);
    service = TestBed.inject(Notifications);
  });

  afterEach(() => TestBed.inject(HttpTestingController).verify());

  async function start(roles: readonly string[] = ['CUSTOMER']): Promise<void> {
    await logInAs(roles);
    TestBed.tick();
  }

  // A stream that has said hello, as the API does on every connection
  async function connected() {
    await start();
    await eventually(() => expect(streams.connections.length).toBe(1));
    streams.last.push('event: connected\ndata: {}\n\n');
    return streams.last;
  }

  it('opens the stream with the access token of the customer', async () => {
    await start();

    await eventually(() => expect(streams.connections.length).toBe(1));
    expect(streams.last.url).toBe('/api/notifications/stream');
    expect(streams.last.authorization).toBe(`Bearer ${TestBed.inject(Session).token()}`);
  });

  it('counts a received transfer as unread, lists it and says so in a snack bar', async () => {
    const connection = await connected();

    connection.push(transfer('received'));

    await eventually(() => expect(service.unread()).toBe(1));
    expect(service.items()[0]).toMatchObject({
      direction: 'received',
      ownIban: OWN,
      otherIban: FRIEND,
      amount: 25,
      currency: 'EUR',
    });
    expect(open).toHaveBeenCalledWith(
      '€25.00 received from ES53 9999 0001 4500 0000 0002',
      'Dismiss',
      { duration: 8000 },
    );
  });

  it('lists a sent transfer without counting it as unread or interrupting with a snack bar', async () => {
    const connection = await connected();

    connection.push(transfer('sent'));

    await eventually(() => expect(service.items().length).toBe(1));
    expect(service.items()[0]).toMatchObject({ direction: 'sent', ownIban: OWN, otherIban: FRIEND });
    expect(service.unread()).toBe(0);
    expect(open).not.toHaveBeenCalled();
  });

  it('reads events that arrive in pieces and puts the newest first', async () => {
    const connection = await connected();
    const first = transfer('received', { transferId: 1 });

    connection.push(first.slice(0, 30));
    connection.push(first.slice(30) + transfer('sent', { transferId: 2 }));

    await eventually(() => expect(service.items().map((n) => n.transferId)).toEqual([2, 1]));
  });

  it('ignores events it does not know and data that is not JSON', async () => {
    const connection = await connected();

    connection.push(':heartbeat\n\nevent: other\ndata: {}\n\nevent: transfer-received\ndata: oops\n\n');
    connection.push(transfer('sent'));

    await eventually(() => expect(service.items().length).toBe(1));
    expect(service.unread()).toBe(0);
  });

  it('ignores a payload that is not a transfer without dropping the stream', async () => {
    const connection = await connected();
    const event = (data: string) => `event: transfer-received\ndata: ${data}\n\n`;

    connection.push(event('null') + event('5') + event('"text"') + event('[]'));
    connection.push(event('{"fromIban":"ES1","toIban":"ES2","amount":"x","currency":"EUR"}'));
    connection.push(event('{"fromIban":1,"toIban":"ES2","amount":5,"currency":"EUR"}'));
    connection.push(event('{"fromIban":"ES1","toIban":"ES2","amount":5}'));
    connection.push(transfer('sent'));

    await eventually(() => expect(service.items().length).toBe(1));
    expect(service.items()[0].direction).toBe('sent');
    expect(service.unread()).toBe(0);
    expect(streams.connections.length).toBe(1);
  });

  it('keeps the last 20 notifications only', async () => {
    const connection = await connected();

    for (let id = 1; id <= 22; id++) {
      connection.push(transfer('sent', { transferId: id }));
    }

    await eventually(() => expect(service.items()[0].transferId).toBe(22));
    expect(service.items().length).toBe(20);
    expect(service.items()[19].transferId).toBe(3);
  });

  it('marks everything read', async () => {
    const connection = await connected();
    connection.push(transfer('received') + transfer('received', { transferId: 32 }));
    await eventually(() => expect(service.unread()).toBe(2));

    service.markAllRead();

    expect(service.unread()).toBe(0);
    expect(service.items().length).toBe(2);
  });

  it('stops and forgets everything when the user logs out', async () => {
    const connection = await connected();
    connection.push(transfer('received'));
    await eventually(() => expect(service.unread()).toBe(1));

    const logout = TestBed.inject(Session).logout();
    TestBed.inject(HttpTestingController).expectOne('/api/auth/logout').flush(null);
    await logout;
    TestBed.tick();

    expect(connection.signal.aborted).toBe(true);
    expect(service.items()).toEqual([]);
    expect(service.unread()).toBe(0);
    await new Promise((resolve) => setTimeout(resolve));
    expect(streams.connections.length).toBe(1);
  });

  it('starts again, with an empty list, when another customer logs in', async () => {
    const connection = await connected();
    connection.push(transfer('received'));
    await eventually(() => expect(service.unread()).toBe(1));

    const other = fakeJwt({ sub: '43', roles: ['CUSTOMER'], exp: 1_900_000_000 });
    const login = TestBed.inject(Session).login({ email: 'luis@example.com', password: 'a-long-password' });
    TestBed.inject(HttpTestingController)
      .expectOne('/api/auth/login')
      .flush({ accessToken: other, tokenType: 'Bearer', expiresIn: 900 });
    await login;
    TestBed.tick();

    expect(connection.signal.aborted).toBe(true);
    expect(service.items()).toEqual([]);
    await eventually(() => expect(streams.connections.length).toBe(2));
    expect(streams.last.authorization).toBe(`Bearer ${other}`);
  });

  it('never opens the stream for an administrator', async () => {
    await start(['ADMIN']);

    await new Promise((resolve) => setTimeout(resolve));
    expect(streams.connections.length).toBe(0);
  });

  describe('when the stream ends or fails', () => {
    function renewedToken(): string {
      return fakeJwt({ sub: '42', roles: ['CUSTOMER'], exp: 1_900_000_500 });
    }

    function answerRefresh(token: string): void {
      TestBed.inject(HttpTestingController)
        .expectOne('/api/auth/refresh')
        .flush({ accessToken: token, tokenType: 'Bearer', expiresIn: 900 });
    }

    it('opens it again after one second', async () => {
      const connection = await connected();

      connection.end();

      await eventually(() => expect(streams.connections.length).toBe(2));
      expect(delays).toEqual([1000]);
    });

    it('waits longer after each failure, up to 30 seconds', async () => {
      streams.answerNext(500, 500, 500, 500, 500, 500);

      await start();

      await eventually(() => expect(streams.connections.length).toBe(7));
      expect(delays).toEqual([1000, 2000, 5000, 10000, 30000, 30000]);
    });

    it('starts again from one second after a stream that stayed up for 30 seconds', async () => {
      streams.answerNext(500, 500);
      await start();
      await eventually(() => expect(streams.connections.length).toBe(3));
      streams.last.push('event: connected\ndata: {}\n\n');
      await eventually(() => expect(timers.waiting(30_000).length).toBe(1));
      timers.fire(30_000);
      await new Promise((resolve) => setTimeout(resolve));

      streams.last.fail(new TypeError('network'));

      await eventually(() => expect(streams.connections.length).toBe(4));
      expect(delays).toEqual([1000, 2000, 1000]);
    });

    it('counts a stream that ends soon after it connected as a failure', async () => {
      await start();

      for (let index = 0; index < 3; index++) {
        await eventually(() => expect(streams.connections.length).toBe(index + 1));
        streams.connections[index].push('event: connected\ndata: {}\n\n');
        streams.connections[index].end();
      }

      // Many tabs make the server drop the oldest stream: waiting longer each time ends that loop
      await eventually(() => expect(streams.connections.length).toBe(4));
      expect(delays).toEqual([1000, 2000, 5000]);
    });

    it('counts a resync for each connection after the first, not for the first', async () => {
      const connection = await connected();
      await eventually(() => expect(timers.waiting(45_000).length).toBe(1));
      expect(service.resync()).toBe(0);

      connection.end();
      await eventually(() => expect(streams.connections.length).toBe(2));
      streams.last.push('event: connected\ndata: {}\n\n');

      await eventually(() => expect(service.resync()).toBe(1));
    });

    it('does not count a resync until the new connection has said hello', async () => {
      const connection = await connected();

      connection.end();

      await eventually(() => expect(streams.connections.length).toBe(2));
      expect(service.resync()).toBe(0);
    });

    it('uses the token the session has by then', async () => {
      const connection = await connected();
      const renewed = renewedToken();
      const refresh = TestBed.inject(Session).refresh();
      answerRefresh(renewed);
      await refresh;

      connection.end();

      await eventually(() => expect(streams.connections.length).toBe(2));
      expect(streams.last.authorization).toBe(`Bearer ${renewed}`);
    });

    it('renews an expired token through the session before it connects', async () => {
      const expired = fakeJwt({ sub: '42', roles: ['CUSTOMER'], exp: 1_000 });
      const login = TestBed.inject(Session).login({ email: 'ana@example.com', password: 'a-long-password' });
      TestBed.inject(HttpTestingController)
        .expectOne('/api/auth/login')
        .flush({ accessToken: expired, tokenType: 'Bearer', expiresIn: 900 });
      await login;
      TestBed.tick();
      const renewed = renewedToken();

      await eventually(() => answerRefresh(renewed));

      await eventually(() => expect(streams.connections.length).toBe(1));
      expect(streams.last.authorization).toBe(`Bearer ${renewed}`);
    });

    it('stops when the session cannot be renewed', async () => {
      const expired = fakeJwt({ sub: '42', roles: ['CUSTOMER'], exp: 1_000 });
      const login = TestBed.inject(Session).login({ email: 'ana@example.com', password: 'a-long-password' });
      TestBed.inject(HttpTestingController)
        .expectOne('/api/auth/login')
        .flush({ accessToken: expired, tokenType: 'Bearer', expiresIn: 900 });
      await login;
      TestBed.tick();

      await eventually(() =>
        TestBed.inject(HttpTestingController)
          .expectOne('/api/auth/refresh')
          .flush({ status: 401 }, { status: 401, statusText: 'Unauthorized' }),
      );

      await new Promise((resolve) => setTimeout(resolve, 10));
      expect(streams.connections.length).toBe(0);
      expect(delays).toEqual([]);
    });

    it('renews the token once on a 401 and connects again at once', async () => {
      streams.answerNext(401);
      await start();
      const renewed = renewedToken();

      await eventually(() => answerRefresh(renewed));

      await eventually(() => expect(streams.connections.length).toBe(2));
      expect(streams.last.authorization).toBe(`Bearer ${renewed}`);
      expect(delays).toEqual([]);
    });

    it('waits and tries again when the renewed token is refused too', async () => {
      streams.answerNext(401, 401);
      await start();
      await eventually(() => answerRefresh(renewedToken()));

      await eventually(() => expect(streams.connections.length).toBe(3));
      // The session is not judged here: a later renewal or the interceptor decides
      expect(delays).toEqual([1000]);
      expect(streams.last.authorization).toBe(`Bearer ${renewedToken()}`);
    });

    it.each([403, 500])('lets go of the connection that answered %s', async (status) => {
      streams.answerNext(status);

      await start();

      await eventually(() => expect(streams.connections[0].cancelled).toBe(true));
      expect(streams.connections[0].signal.aborted).toBe(true);
    });

    it('lets go of the connection that answered 401 before it renews', async () => {
      streams.answerNext(401);
      await start();

      await eventually(() => answerRefresh(renewedToken()));

      await eventually(() => expect(streams.connections.length).toBe(2));
      expect(streams.connections[0].cancelled).toBe(true);
      expect(streams.connections[0].signal.aborted).toBe(true);
    });

    it('gives up on a stream that sends nothing for 45 seconds and connects again', async () => {
      const connection = await connected();
      connection.push(':heartbeat\n\n');
      await eventually(() => expect(timers.waiting(45_000).length).toBe(1));

      timers.fire(45_000);

      await eventually(() => expect(streams.connections.length).toBe(2));
      expect(connection.signal.aborted).toBe(true);
      expect(delays).toEqual([1000]);
    });

    it('starts the 45 seconds again with every chunk, comments included', async () => {
      const connection = await connected();
      await eventually(() => expect(timers.waiting(45_000).length).toBe(1));
      const first = timers.waiting(45_000)[0];

      connection.push(':heartbeat\n\n');

      await eventually(() => expect(timers.waiting(45_000)[0]).not.toBe(first));
      expect(timers.waiting(45_000).length).toBe(1);
    });

    it('stops on a 403 without trying again', async () => {
      streams.answerNext(403);

      await start();

      await eventually(() => expect(streams.connections.length).toBe(1));
      await new Promise((resolve) => setTimeout(resolve, 10));
      expect(streams.connections.length).toBe(1);
      expect(delays).toEqual([]);
    });
  });
});
