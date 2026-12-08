import { TestBed } from '@angular/core/testing';
import { AccessCards } from './access-cards';

describe('AccessCards', () => {
  async function open(): Promise<HTMLElement> {
    const fixture = TestBed.createComponent(AccessCards);
    await fixture.whenStable();
    return fixture.nativeElement;
  }

  it('says why every way in has the same rules', async () => {
    const page = await open();

    expect(page.querySelector('section')?.id).toBe('developers');
    expect(page.querySelector('h2')?.textContent).toBe('Built like a real bank');
    expect(page.querySelector('.intro p')?.textContent).toContain(
      'an account that is not yours is not yours, whoever asks.',
    );
  });

  it('has a card for agents, gRPC and the API, each with its snippet', async () => {
    const page = await open();
    const cards = Array.from(page.querySelectorAll('.card'));
    const snippet = (i: number) => cards[i].querySelector('pre.call')?.textContent;

    expect(cards.map((c) => c.querySelector('h3')?.textContent)).toEqual([
      'Agents use the same rules',
      'Binary calls over gRPC',
      'Read the API',
    ]);
    expect(snippet(0)).toContain('tools/call get_balance');
    expect(snippet(0)).toContain('"isError": true');
    expect(snippet(1)).toContain('-H "authorization: Bearer …"');
    expect(snippet(1)).toContain('PermissionDenied');
    expect(snippet(2)).toContain('GET /api/accounts/{iban}');
    expect(snippet(2)).toContain('API-Version: 2.0');
  });

  it('tells the story of each card before its snippet', async () => {
    const page = await open();
    const cards = Array.from(page.querySelectorAll('.card'));

    expect(cards[0].querySelector('.agent')?.textContent).toContain('ES96 9999 0001 4300 0000 0005');
    expect(cards[0].querySelector('.bank')?.textContent).toContain('Access denied');
    expect(cards[1].querySelector('.contract')?.textContent).toContain('rpc GetBalance(GetBalanceRequest)');
    expect(cards[1].querySelector('.contract')?.textContent).toContain('service BankService');
    const endpoints = Array.from(cards[2].querySelectorAll('.endpoints li')).map((li) => [
      li.querySelector('.method')?.textContent,
      li.querySelector('code')?.textContent,
      li.querySelector('.status')?.textContent,
    ]);
    expect(endpoints).toEqual([
      ['POST', '/api/customers', '201'],
      ['POST', '/api/auth/login', '200'],
      ['GET', '/api/accounts/{iban}', '200'],
      ['POST', '/api/accounts/{iban}/cards', '201'],
    ]);
  });

  it('links only the API card, to the docs the backend serves', async () => {
    const page = await open();
    const links = Array.from(page.querySelectorAll('.card a'));

    expect(links).toHaveLength(1);
    expect(links[0].getAttribute('href')).toBe('/scalar');
  });

  it('scrolls sideways by itself and can be reached with the keyboard', async () => {
    const page = await open();
    const row = page.querySelector('.row');

    expect(row?.getAttribute('tabindex')).toBe('0');
    expect(row?.getAttribute('role')).toBe('region');
    expect(row?.getAttribute('aria-label')).toBe('Ways into the bank');
  });
});
