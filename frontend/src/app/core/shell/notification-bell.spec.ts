import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatMenuHarness } from '@angular/material/menu/testing';
import { MatSnackBar } from '@angular/material/snack-bar';
import { provideRouter } from '@angular/router';
import { eventually, FakeStreams } from '../../../testing/fake-stream';
import { logInAs } from '../../../testing/log-in';
import { NOTIFICATION_FETCH, NOTIFICATION_WAIT } from '../notifications/notifications';
import { NotificationBell } from './notification-bell';

const OWN = 'ES8099990001450000000001';
const FRIEND = 'ES5399990001450000000002';

function transfer(kind: 'received' | 'sent', transferId: number, amount: number): string {
  const data = {
    transferId,
    fromIban: kind === 'received' ? FRIEND : OWN,
    toIban: kind === 'received' ? OWN : FRIEND,
    amount,
    currency: 'EUR',
    completedAt: '2026-12-05T10:00:00Z',
  };
  return `event: transfer-${kind}\ndata: ${JSON.stringify(data)}\n\n`;
}

describe('NotificationBell', () => {
  let streams: FakeStreams;
  let fixture: ComponentFixture<NotificationBell>;

  beforeEach(() => {
    streams = new FakeStreams();
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        { provide: NOTIFICATION_FETCH, useValue: streams.fetch },
        { provide: NOTIFICATION_WAIT, useValue: () => new Promise<void>(() => undefined) },
      ],
    });
    vi.spyOn(TestBed.inject(MatSnackBar), 'open').mockImplementation(() => undefined as never);
  });

  async function show(roles: readonly string[] = ['CUSTOMER']): Promise<void> {
    fixture = TestBed.createComponent(NotificationBell);
    await logInAs(roles);
    await fixture.whenStable();
  }

  function button(): HTMLButtonElement | null {
    return fixture.nativeElement.querySelector('button');
  }

  function badge(): HTMLElement | null {
    return fixture.nativeElement.querySelector('.mat-badge-content');
  }

  async function receive(...events: string[]): Promise<void> {
    await eventually(() => expect(streams.connections.length).toBe(1));
    streams.last.push(events.join(''));
    await eventually(() => {
      fixture.detectChanges();
      expect(button()?.getAttribute('aria-label')).not.toBe('Notifications, 0 unread');
    });
  }

  it('shows a bell with no badge while nothing is unread', async () => {
    await show();

    expect(button()?.getAttribute('aria-label')).toBe('Notifications, 0 unread');
    expect(button()?.classList.contains('mat-badge-hidden')).toBe(true);
  });

  it('shows the unread count on the badge and in the name of the button', async () => {
    await show();

    await receive(transfer('received', 1, 25), transfer('received', 2, 10));

    expect(button()?.getAttribute('aria-label')).toBe('Notifications, 2 unread');
    expect(badge()?.textContent?.trim()).toBe('2');
  });

  it('does not count a sent transfer as unread', async () => {
    await show();
    await receive(transfer('received', 1, 25));

    streams.last.push(transfer('sent', 2, 5));

    await eventually(() => {
      fixture.detectChanges();
      expect(button()?.getAttribute('aria-label')).toBe('Notifications, 1 unread');
    });
  });

  it('lists the notifications newest first and marks them read when it opens', async () => {
    await show();
    await receive(transfer('received', 1, 25), transfer('sent', 2, 5));
    const menu = await TestbedHarnessEnvironment.loader(fixture).getHarness(MatMenuHarness);

    await menu.open();

    const entries = await menu.getItems();
    const texts = await Promise.all(entries.map((entry) => entry.getText()));
    expect(texts.length).toBe(2);
    expect(texts[0]).toContain('Sent');
    expect(texts[0]).toContain('€5.00');
    expect(texts[0]).toContain('ES53 9999 0001 4500 0000 0002');
    expect(texts[1]).toContain('Received');
    expect(texts[1]).toContain('€25.00');
    expect(texts[1]).toContain('ES53 9999 0001 4500 0000 0002');
    expect(button()?.getAttribute('aria-label')).toBe('Notifications, 0 unread');
  });

  it('says there is nothing yet when the list is empty', async () => {
    await show();
    const menu = await TestbedHarnessEnvironment.loader(fixture).getHarness(MatMenuHarness);

    await menu.open();

    const entries = await menu.getItems();
    expect(await entries[0].getText()).toContain('No notifications yet');
  });

  it('is not there for an administrator', async () => {
    await show(['ADMIN']);

    expect(button()).toBeNull();
  });
});
