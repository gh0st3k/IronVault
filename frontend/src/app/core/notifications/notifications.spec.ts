import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatSnackBar } from '@angular/material/snack-bar';
import { eventually, FakeStreams } from '../../../testing/fake-stream';
import { logInAs } from '../../../testing/log-in';
import { Session } from '../auth/session';
import { Notifications, NOTIFICATION_FETCH, NOTIFICATION_WAIT } from './notifications';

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
  let service: Notifications;
  let snackBar: MatSnackBar;
  let open: ReturnType<typeof vi.spyOn>;

  beforeEach(() => {
    streams = new FakeStreams();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        { provide: NOTIFICATION_FETCH, useValue: streams.fetch },
        { provide: NOTIFICATION_WAIT, useValue: () => Promise.resolve() },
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
    expect(service.last()?.transferId).toBe(2);
  });

  it('ignores events it does not know and data that is not JSON', async () => {
    const connection = await connected();

    connection.push(':heartbeat\n\nevent: other\ndata: {}\n\nevent: transfer-received\ndata: oops\n\n');
    connection.push(transfer('sent'));

    await eventually(() => expect(service.items().length).toBe(1));
    expect(service.unread()).toBe(0);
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

  it('never opens the stream for an administrator', async () => {
    await start(['ADMIN']);

    await new Promise((resolve) => setTimeout(resolve));
    expect(streams.connections.length).toBe(0);
  });
});
