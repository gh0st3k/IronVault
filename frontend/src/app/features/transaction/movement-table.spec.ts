import { formatDate } from '@angular/common';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { TransactionResponse, TransactionType } from './models';
import { MovementTable } from './movement-table';

function movement(overrides: Partial<TransactionResponse> = {}): TransactionResponse {
  return {
    id: 7,
    type: 'DEPOSIT',
    amount: 100,
    balanceAfter: 1250.5,
    currency: 'EUR',
    counterpartyIban: null,
    description: 'Salary',
    createdAt: '2026-12-05T10:30:00Z',
    ...overrides,
  };
}

describe('MovementTable', () => {
  let fixture: ComponentFixture<MovementTable>;

  async function show(movements: TransactionResponse[]): Promise<void> {
    fixture = TestBed.createComponent(MovementTable);
    fixture.componentRef.setInput('movements', movements);
    await fixture.whenStable();
  }

  function rows(): HTMLElement[] {
    return Array.from(fixture.nativeElement.querySelectorAll('tr.movement'));
  }

  function cell(row: HTMLElement, name: string): string {
    return row.querySelector(`.${name}`)?.textContent?.replace(/\s+/g, ' ').trim() ?? '';
  }

  it('shows one row per movement, with its date in local time and the balance after it', async () => {
    await show([movement(), movement({ id: 8, description: 'Rent' })]);

    expect(rows().length).toBe(2);
    const [first] = rows();
    expect(cell(first, 'date')).toBe(
      formatDate('2026-12-05T10:30:00Z', 'MMM d, y, h:mm a', 'en-US'),
    );
    expect(cell(first, 'description')).toContain('Salary');
    expect(cell(first, 'balance')).toBe('€1,250.50');
  });

  it('prints the other account of a transfer in groups of four', async () => {
    await show([movement({ type: 'TRANSFER_OUT', counterpartyIban: 'ES5399990001450000000002' })]);

    expect(cell(rows()[0], 'counterparty')).toBe('ES53 9999 0001 4500 0000 0002');
  });

  it('marks a movement with no other account with a dash, not an empty cell', async () => {
    await show([movement({ counterpartyIban: null })]);

    expect(cell(rows()[0], 'counterparty')).toBe('–');
  });

  it('names the type when the movement has no description', async () => {
    await show([movement({ type: 'CARD_PAYMENT', description: null })]);

    expect(cell(rows()[0], 'description')).toBe('Card payment');
  });

  it.each<[TransactionType, string, boolean]>([
    ['DEPOSIT', '+€100.00', true],
    ['TRANSFER_IN', '+€100.00', true],
    ['WITHDRAWAL', '−€100.00', false],
    ['TRANSFER_OUT', '−€100.00', false],
    ['CARD_PAYMENT', '−€100.00', false],
    ['AUTOMATED_PAYMENT', '−€100.00', false],
  ])('signs a %s as %s, in green only when money came in', async (type, text, green) => {
    await show([movement({ type })]);

    const amount = rows()[0].querySelector('.amount')!;
    expect(amount.textContent?.trim()).toBe(text);
    expect(amount.classList.contains('iv-amount--credit')).toBe(green);
  });
});
