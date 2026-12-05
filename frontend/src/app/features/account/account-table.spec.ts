import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AccountTable } from './account-table';
import { AccountResponse } from './models';

function account(overrides: Partial<AccountResponse>): AccountResponse {
  return {
    iban: 'ES8099990001450000000001',
    type: 'CHECKING',
    currency: 'EUR',
    balance: 0,
    status: 'ACTIVE',
    createdAt: '2026-12-01T10:00:00Z',
    ...overrides,
  };
}

describe('AccountTable', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
  });

  async function render(accounts: AccountResponse[], linked = true): Promise<HTMLElement[]> {
    const fixture = TestBed.createComponent(AccountTable);
    fixture.componentRef.setInput('accounts', accounts);
    fixture.componentRef.setInput('linked', linked);
    await fixture.whenStable();
    return Array.from(fixture.nativeElement.querySelectorAll('.account'));
  }

  it('shows each account with its IBAN in groups, type, status and balance', async () => {
    const [first, second] = await render([
      account({ balance: 1234.5 }),
      account({ iban: 'GB33BUKB20201555555555', type: 'SAVINGS', currency: 'GBP', balance: 80 }),
    ]);

    expect(first.querySelector('.iban')?.textContent?.trim()).toBe('ES80 9999 0001 4500 0000 0001');
    expect(first.querySelector('.type')?.textContent).toContain('Checking');
    expect(first.querySelector('.status')?.textContent?.trim()).toBe('Active');
    expect(first.querySelector('.iv-amount')?.textContent?.trim()).toBe('€1,234.50');
    expect(second.querySelector('.type')?.textContent).toContain('Savings');
    expect(second.querySelector('.iv-amount')?.textContent?.trim()).toBe('£80.00');
  });

  it('links each account to its own page', async () => {
    const [row] = await render([account({})]);

    expect(row.querySelector('a')?.getAttribute('href')).toBe('/accounts/ES8099990001450000000001');
  });

  it('shows the accounts without links when read only', async () => {
    const [row] = await render([account({})], false);

    expect(row.querySelector('a')).toBeNull();
    expect(row.querySelector('.iban')?.textContent?.trim()).toBe('ES80 9999 0001 4500 0000 0001');
  });

  it('puts closed accounts last, dimmed', async () => {
    const rows = await render([
      account({ iban: 'ES0000000000000000000001', status: 'CLOSED' }),
      account({ iban: 'ES0000000000000000000002', status: 'FROZEN' }),
    ]);

    expect(rows.map((row) => row.querySelector('.status')?.textContent?.trim())).toEqual([
      'Frozen',
      'Closed',
    ]);
    expect(rows[1].classList).toContain('account--closed');
  });
});
