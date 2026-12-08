import {
  compactIban,
  groupIban,
  IbanPipe,
  ibanChecksumOk,
  ibanComplete,
  looksLikeIban,
} from './iban-pipe';

describe('IbanPipe', () => {
  const pipe = new IbanPipe();

  it('prints a valid IBAN in groups of four', () => {
    expect(pipe.transform('ES9121000418450200051332')).toBe('ES91 2100 0418 4502 0005 1332');
  });

  it('keeps a short last group', () => {
    expect(pipe.transform('DE89370400440532013000')).toBe('DE89 3704 0044 0532 0130 00');
  });

  it('regroups an IBAN typed with spaces or in lower case', () => {
    expect(pipe.transform(' es91 2100 04184502 0005 1332 ')).toBe('ES91 2100 0418 4502 0005 1332');
  });

  it('leaves null alone', () => {
    expect(pipe.transform(null)).toBeNull();
  });

  it('leaves undefined alone', () => {
    expect(pipe.transform(undefined)).toBeUndefined();
  });

  it('leaves an empty value alone', () => {
    expect(pipe.transform('')).toBe('');
  });

  it('leaves a value that is not an IBAN as it is', () => {
    expect(pipe.transform('not an iban')).toBe('not an iban');
  });
});

describe('compactIban', () => {
  it('removes the spaces and capitalises an IBAN as people type it', () => {
    expect(compactIban(' es53 9999 0001 4500 0000 0002 ')).toBe('ES5399990001450000000002');
  });
});

describe('looksLikeIban', () => {
  it.each(['ES5399990001450000000002', 'es53 9999 0001 4500 0000 0002'])('accepts %s', (value) => {
    expect(looksLikeIban(value)).toBe(true);
  });

  it.each(['', 'ES53', '5399990001450000000002', 'ES53-9999-0001'])('refuses %s', (value) => {
    expect(looksLikeIban(value)).toBe(false);
  });
});

describe('ibanChecksumOk', () => {
  it.each([
    'ES9121000418450200051332',
    'es53 9999 0001 4500 0000 0002',
    'ES8099990001450000000001',
    'DE89370400440532013000',
  ])('accepts %s, whose check digits are right', (value) => {
    expect(ibanChecksumOk(value)).toBe(true);
  });

  it.each([
    ['one digit typed wrong', 'ES9121000418450200051333'],
    ['two digits swapped', 'ES9121000418450200053132'],
    ['the wrong check digits', 'ES9221000418450200051332'],
  ])('refuses an IBAN with %s', (_typo, value) => {
    expect(ibanChecksumOk(value)).toBe(false);
  });

  it.each(['', 'ES91', 'not an iban'])('refuses %s, which is not an IBAN at all', (value) => {
    expect(ibanChecksumOk(value)).toBe(false);
  });
});

describe('ibanComplete', () => {
  it('knows a Spanish IBAN has 24 characters', () => {
    expect(ibanComplete('ES91 2100 0418 4502 0005 133')).toBe(false);
    expect(ibanComplete('ES91 2100 0418 4502 0005 1332')).toBe(true);
  });

  it('cannot tell for a country whose length it does not know', () => {
    expect(ibanComplete('DE89370400440532013000')).toBe(false);
  });
});

describe('groupIban', () => {
  it('puts what is typed in groups of four, in capitals', () => {
    expect(groupIban('es9121000418')).toBe('ES91 2100 0418');
  });

  it('regroups an IBAN pasted with its own spacing, line breaks or dashes', () => {
    expect(groupIban(' ES91 2100\n0418-4502 00051332\t')).toBe('ES91 2100 0418 4502 0005 1332');
  });

  it('drops the word IBAN a copied IBAN may start with', () => {
    expect(groupIban('IBAN ES91 2100 0418 4502 0005 1332')).toBe('ES91 2100 0418 4502 0005 1332');
  });

  it('leaves no space after a last group of four', () => {
    expect(groupIban('ES912100')).toBe('ES91 2100');
  });
});
