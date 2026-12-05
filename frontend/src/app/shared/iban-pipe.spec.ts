import { IbanPipe } from './iban-pipe';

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
