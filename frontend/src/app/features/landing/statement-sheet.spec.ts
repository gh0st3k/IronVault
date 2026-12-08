import { TestBed } from '@angular/core/testing';
import { provideLanguage } from '../../core/i18n/provide-language';
import { StatementSheet } from './statement-sheet';

describe('StatementSheet', () => {
  async function open(): Promise<HTMLElement> {
    const fixture = TestBed.createComponent(StatementSheet);
    await fixture.whenStable();
    return fixture.nativeElement;
  }

  it('shows the statement with its four balances and the count of movements', async () => {
    const page = await open();
    const rows = Array.from(page.querySelectorAll('dl div')).map((row) => [
      row.querySelector('dt')?.textContent,
      row.querySelector('dd')?.textContent,
    ]);

    expect(page.querySelector('.sheet h3')?.textContent).toBe('Statement, November 2026');
    expect(rows).toEqual([
      ['Opening balance', '€2,480.00'],
      ['Money in', '€1,115.50'],
      ['Money out', '€875.30'],
      ['Closing balance', '€2,720.20'],
    ]);
    expect(page.querySelector('.count')?.textContent).toBe('14 movements');
  });

  it('keeps the figures aligned: tabular and on the right', async () => {
    const page = await open();

    for (const figure of Array.from(page.querySelectorAll('dd'))) {
      expect(figure.classList).toContain('iv-figures');
    }
  });

  it('says the four things about the record', async () => {
    const page = await open();

    expect(page.querySelector('h2')?.textContent).toBe('Every movement on record');
    expect(page.querySelectorAll('.iv-lp-features p')).toHaveLength(4);
    expect(page.querySelector('.iv-lp-features')?.textContent).toContain(
      'An audit line for every transfer, written after it commits.',
    );
  });

  it('writes the amounts the way the language the app runs in does', async () => {
    TestBed.configureTestingModule({ providers: [provideLanguage('es')] });
    const page = await open();

    expect(Array.from(page.querySelectorAll('dd')).map((figure) => figure.textContent)).toEqual([
      '2.480,00\u00a0€',
      '1.115,50\u00a0€',
      '875,30\u00a0€',
      '2.720,20\u00a0€',
    ]);
  });
});
