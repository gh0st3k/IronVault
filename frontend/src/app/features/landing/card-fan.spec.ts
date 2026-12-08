import { TestBed } from '@angular/core/testing';
import { CardFan } from './card-fan';

describe('CardFan', () => {
  async function open(): Promise<HTMLElement> {
    const fixture = TestBed.createComponent(CardFan);
    await fixture.whenStable();
    return fixture.nativeElement;
  }

  it('draws three cards with the wordmark and a masked number each', async () => {
    const page = await open();
    const cards = Array.from(page.querySelectorAll('.card'));

    expect(cards).toHaveLength(3);
    expect(cards.map((c) => c.querySelector('.number')?.textContent?.trim())).toEqual([
      '•••• 4821',
      '•••• 7305',
      '•••• 1196',
    ]);
    expect(cards.map((c) => c.querySelector('.expiry .iv-figures')?.textContent)).toEqual([
      '09/29',
      '03/30',
      '11/28',
    ]);
    for (const card of cards) {
      expect(card.querySelector('.type')?.textContent).toBe('Debit');
      expect(card.querySelector('iv-brand.mark')?.getAttribute('aria-label')).toBe('IronVault');
      expect(card.querySelector('.chip')).not.toBeNull();
    }
  });

  it('never prints more than the last four digits', async () => {
    const page = await open();

    expect(page.querySelector('.iv-lp-media')?.textContent).not.toMatch(/\d{5,}/);
  });

  it('describes the picture once and says the four things a customer can do', async () => {
    const page = await open();

    expect(page.querySelector('.iv-lp-media')?.getAttribute('role')).toBe('img');
    expect(page.querySelector('h2')?.textContent).toBe('Cards you control');
    expect(page.querySelectorAll('.iv-lp-features p')).toHaveLength(4);
    expect(page.querySelector('.iv-lp-features p')?.textContent?.trim()).toBe(
      'Block it in one tap. Unblock it when the card turns up.',
    );
    expect(page.querySelector('section')?.id).toBe('cards');
  });
});
