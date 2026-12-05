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
  const last = signal<TransferNotice | undefined>(undefined);
  let reloads: number;

  @Component({ template: '' })
  class Page {
    constructor() {
      reloadOnTransfer(() => [MINE], () => reloads++);
    }
  }

  function create(): void {
    TestBed.createComponent(Page);
    TestBed.tick();
  }

  beforeEach(() => {
    last.set(undefined);
    reloads = 0;
    TestBed.configureTestingModule({
      providers: [{ provide: Notifications, useValue: { last } }],
    });
  });

  it('reloads when a notification names one of the IBANs of the page', () => {
    create();

    last.set(notice(1, MINE, OTHER));
    TestBed.tick();

    expect(reloads).toBe(1);
  });

  it('reloads when the other side of the transfer is one of the IBANs of the page', () => {
    create();

    last.set(notice(1, THIRD, MINE));
    TestBed.tick();

    expect(reloads).toBe(1);
  });

  it('leaves the page alone for a transfer between other accounts', () => {
    create();

    last.set(notice(1, OTHER, THIRD));
    TestBed.tick();

    expect(reloads).toBe(0);
  });

  it('does not react to a notification that was already there when the page opened', () => {
    last.set(notice(1, MINE, OTHER));

    create();

    expect(reloads).toBe(0);
  });

  it('reloads once for each new notification', () => {
    create();

    last.set(notice(1, MINE, OTHER));
    TestBed.tick();
    last.set(notice(2, MINE, THIRD));
    TestBed.tick();

    expect(reloads).toBe(2);
  });
});
