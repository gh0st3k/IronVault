import { formatDate } from '@angular/common';
import { BreakpointObserver } from '@angular/cdk/layout';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { provideLanguage } from '../../core/i18n/provide-language';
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

  it('writes the date and the time the way the language of the app does', async () => {
    TestBed.configureTestingModule({ providers: [provideLanguage('es')] });
    await show([movement()]);

    // Day before month, and a 24-hour clock
    expect(cell(rows()[0], 'date')).toMatch(/^5 dic 2026, \d{1,2}:\d{2}$/);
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

  describe('on a phone', () => {
    beforeEach(() => {
      TestBed.overrideProvider(BreakpointObserver, {
        useValue: { observe: () => of({ matches: true, breakpoints: {} }) },
      });
    });

    function lines(): HTMLElement[] {
      return Array.from(fixture.nativeElement.querySelectorAll('li.movement'));
    }

    it('shows each movement as a row with its amount, and no table', async () => {
      await show([
        movement({ description: 'Salary' }),
        movement({ id: 8, type: 'WITHDRAWAL', amount: 40, description: 'Cash' }),
      ]);

      expect(fixture.nativeElement.querySelector('table')).toBeNull();
      expect(lines().map((row) => row.querySelector('.amount')?.textContent?.trim())).toEqual([
        '+€100.00',
        '−€40.00',
      ]);
    });

    it('puts the description first, then the type and the date, and keeps credit green', async () => {
      await show([movement({ description: 'Salary' })]);

      const [row] = lines();
      expect(row.querySelector('.text')?.textContent?.trim()).toBe('Salary');
      expect(row.querySelector('.meta')?.textContent?.replace(/\s+/g, ' ').trim()).toBe(
        'Deposit · ' + formatDate('2026-12-05T10:30:00Z', 'MMM d, y', 'en-US'),
      );
      expect(row.querySelector('.amount')?.classList.contains('iv-amount--credit')).toBe(true);
    });

    it('leaves out the balance and the other account', async () => {
      await show([
        movement({ type: 'TRANSFER_OUT', counterpartyIban: 'ES5399990001450000000002' }),
      ]);

      expect(lines()[0].textContent).not.toContain('ES53');
      expect(lines()[0].textContent).not.toContain('1,250.50');
    });
  });
});
