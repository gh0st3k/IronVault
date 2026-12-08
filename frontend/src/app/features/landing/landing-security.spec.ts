import { TestBed } from '@angular/core/testing';
import { LandingSecurity } from './landing-security';

describe('LandingSecurity', () => {
  it('says the five promises, each with a lead and a continuation', async () => {
    const fixture = TestBed.createComponent(LandingSecurity);
    await fixture.whenStable();
    const page: HTMLElement = fixture.nativeElement;
    const sentences = Array.from(page.querySelectorAll('.iv-lp-features p'));

    expect(page.querySelector('section')?.id).toBe('security');
    expect(page.querySelector('h2')?.textContent).toBe('Safe by design');
    expect(sentences.map((p) => p.querySelector('strong')?.textContent)).toEqual([
      'Passwords hashed with Argon2id.',
      'Sessions that expire.',
      'Limits per client.',
      'Transfers that never pay twice.',
      'Your accounts are yours.',
    ]);
    expect(sentences[1].textContent?.replace(/\s+/g, ' ').trim()).toBe(
      'Sessions that expire. A login lasts 15 minutes and renews from a cookie no script can read.',
    );
  });
});
