import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Notifications, TransferNotice } from './notifications';
import { reloadOnTransfer } from './reload-on-transfer';

const MINE = 'ES8099990001450000000001';
const OTHER = 'ES5399990001450000000002';
const THIRD = 'ES2799990001450000000003';

function notice(id: number, ownIban: string, otherIban: string): TransferNotice {
  return {
    id,
    direction: 'received',
    transferId: id,
    ownIban,
    otherIban,
    amount: 5,
    currency: 'EUR',
    completedAt: '2026-12-05T10:00:00Z',
  };
}

describe('reloadOnTransfer', () => {
  // The list of the service, newest first. A test adds to it as events arrive
  const items = signal<readonly TransferNotice[]>([]);
  // Goes up when the stream came back after a gap and may have missed events
  const resync = signal(0);
  let reloads: number;

  @Component({ template: '' })
  class Page {
    constructor() {
      reloadOnTransfer(() => [MINE], () => reloads++);
    }
  }

  function arrive(...notices: TransferNotice[]): void {
    items.update((list) => [...notices.reverse(), ...list]);
  }

  function create(): void {
    TestBed.createComponent(Page);
    TestBed.tick();
  }

  beforeEach(() => {
    items.set([]);
    resync.set(0);
    reloads = 0;
    TestBed.configureTestingModule({
      providers: [{ provide: Notifications, useValue: { items, resync } }],
    });
  });

  it('reloads when a notification names one of the IBANs of the page', () => {
    create();

    arrive(notice(1, MINE, OTHER));
    TestBed.tick();

    expect(reloads).toBe(1);
  });

  it('reloads when the other side of the transfer is one of the IBANs of the page', () => {
    create();

    arrive(notice(1, THIRD, MINE));
    TestBed.tick();

    expect(reloads).toBe(1);
  });

  it('leaves the page alone for a transfer between other accounts', () => {
    create();

    arrive(notice(1, OTHER, THIRD));
    TestBed.tick();

    expect(reloads).toBe(0);
  });

  it('does not react to a notification that was already there when the page opened', () => {
    arrive(notice(1, MINE, OTHER));

    create();

    expect(reloads).toBe(0);
  });

  it('reloads once for each new notification', () => {
    create();

    arrive(notice(1, MINE, OTHER));
    TestBed.tick();
    arrive(notice(2, MINE, THIRD));
    TestBed.tick();

    expect(reloads).toBe(2);
  });

  it('reloads when the notification that names it came together with a newer one that does not', () => {
    create();

    // Two events in one chunk: the page runs once for both, and must not look at the newest only
    arrive(notice(1, MINE, OTHER), notice(2, OTHER, THIRD));
    TestBed.tick();

    expect(reloads).toBe(1);
  });

  it('does not reload again for notifications it has already seen', () => {
    create();
    arrive(notice(1, MINE, OTHER));
    TestBed.tick();

    arrive(notice(2, OTHER, THIRD));
    TestBed.tick();

    expect(reloads).toBe(1);
  });

  it('reloads when the stream came back after a gap, whatever the IBANs', () => {
    create();

    resync.set(1);
    TestBed.tick();

    expect(reloads).toBe(1);
  });

  it('does not count the resync the page found when it opened', () => {
    resync.set(3);

    create();

    expect(reloads).toBe(0);
  });
});
