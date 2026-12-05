import { ComponentFixture, TestBed } from '@angular/core/testing';
import { CardTile } from './card-tile';
import { CardResponse } from './models';

function card(overrides: Partial<CardResponse> = {}): CardResponse {
  return {
    id: 5,
    maskedNumber: '**** **** **** 5678',
    expiry: '12/30',
    type: 'DEBIT',
    status: 'ACTIVE',
    dailyLimit: 600,
    accountIban: 'ES8099990001450000000001',
    ...overrides,
  };
}

describe('CardTile', () => {
  let fixture: ComponentFixture<CardTile>;

  function show(value: CardResponse, currency = 'EUR'): HTMLElement {
    fixture = TestBed.createComponent(CardTile);
    fixture.componentRef.setInput('card', value);
    fixture.componentRef.setInput('currency', currency);
    fixture.detectChanges();
    return fixture.nativeElement;
  }

  it('prints the number masked, with dots instead of the asterisks of the API', () => {
    const tile = show(card());

    expect(tile.querySelector('.number')?.textContent?.trim()).toBe('•••• •••• •••• 5678');
    expect(tile.textContent).not.toContain('*');
  });

  it('shows the type, the expiry, the status and the daily limit as money', () => {
    const tile = show(card({ dailyLimit: 1500 }), 'USD');

    expect(tile.querySelector('.type')?.textContent?.trim()).toBe('Debit card');
    expect(tile.querySelector('.expiry')?.textContent).toContain('12/30');
    expect(tile.querySelector('.iv-status')?.textContent?.trim()).toBe('Active');
    expect(tile.querySelector('.limit')?.textContent).toContain('$1,500.00');
  });

  it('names the card for assistive technology with its last digits and status', () => {
    const tile = show(card({ status: 'BLOCKED' }));

    expect(tile.querySelector('article')?.getAttribute('aria-label')).toBe(
      'Debit card ending 5678, Blocked',
    );
  });

  it.each([
    ['ACTIVE', 'Active'],
    ['BLOCKED', 'Blocked'],
    ['CANCELLED', 'Cancelled'],
  ] as const)('marks a %s card with its status for the styles', (status, label) => {
    const tile = show(card({ status }));

    expect(tile.querySelector('article')?.getAttribute('data-status')).toBe(status);
    expect(tile.querySelector('.iv-status')?.textContent?.trim()).toBe(label);
  });

  // Dimming the whole tile fades its text below the contrast the app promises (WCAG AA); the state
  // is shown by the chip, the border and the ground instead
  it.each(['ACTIVE', 'BLOCKED', 'CANCELLED'] as const)('does not fade the text of a %s card', (status) => {
    const tile = show(card({ status }));

    const opacity = getComputedStyle(tile.querySelector('article')!).opacity;
    expect(opacity === '' || opacity === '1').toBe(true);
  });
});
