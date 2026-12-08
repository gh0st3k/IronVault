import { TestBed } from '@angular/core/testing';
import { LandingFooter } from './landing-footer';

describe('LandingFooter', () => {
  async function open(): Promise<HTMLElement> {
    const fixture = TestBed.createComponent(LandingFooter);
    await fixture.whenStable();
    return fixture.nativeElement;
  }

  const hrefs = (page: HTMLElement) =>
    Object.fromEntries(
      Array.from(page.querySelectorAll('a')).map((a) => [a.textContent?.trim(), a.getAttribute('href')]),
    );

  it('says that the bank is simulated and that the project is from the course', async () => {
    const page = await open();

    expect(page.textContent).toContain('A simulated bank. The money is not real.');
    expect(page.querySelector('.legal')?.textContent?.replace(/\s+/g, ' ').trim()).toBe(
      'IronVault is a university project for Enxeñaría de Servizos (USC). Use a password you use nowhere else.',
    );
  });

  it('has a Product column that points at the sections', async () => {
    const page = await open();

    expect(hrefs(page)).toMatchObject({
      Accounts: '#accounts',
      Cards: '#cards',
      Security: '#security',
    });
  });

  it('has a Developers column with the API docs and the repository', async () => {
    const page = await open();

    expect(hrefs(page)).toMatchObject({
      'API docs': '/scalar',
      'GitHub repository': 'https://github.com/gh0st3k/IronVault',
    });
    expect(Array.from(page.querySelectorAll('h2')).map((h) => h.textContent)).toEqual([
      'Product',
      'Developers',
    ]);
  });
});
