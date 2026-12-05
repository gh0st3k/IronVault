import { contactPatch } from './contact-patch';

const BEFORE = { email: 'ana@example.com', phone: '+34 600 000 000', address: 'Rúa do Vilar 1' };

describe('contactPatch', () => {
  it('is empty when nothing changed', () => {
    expect(contactPatch(BEFORE, { ...BEFORE })).toEqual([]);
  });

  it('tests the old value and then replaces it, for a field that changed', () => {
    expect(contactPatch(BEFORE, { ...BEFORE, email: 'ana.new@example.com' })).toEqual([
      { op: 'test', path: '/email', value: 'ana@example.com' },
      { op: 'replace', path: '/email', value: 'ana.new@example.com' },
    ]);
  });

  it('sends only the fields that changed, in the order of the form', () => {
    const patch = contactPatch(BEFORE, { ...BEFORE, address: 'Praza 2', phone: '+34 611 111 111' });

    expect(patch).toEqual([
      { op: 'test', path: '/phone', value: '+34 600 000 000' },
      { op: 'replace', path: '/phone', value: '+34 611 111 111' },
      { op: 'test', path: '/address', value: 'Rúa do Vilar 1' },
      { op: 'replace', path: '/address', value: 'Praza 2' },
    ]);
  });

  it('trims what the customer typed and ignores a change that is only spaces', () => {
    const patch = contactPatch(BEFORE, {
      email: '  ana@example.com ',
      phone: ' +34 611 111 111 ',
      address: BEFORE.address,
    });

    expect(patch).toEqual([
      { op: 'test', path: '/phone', value: '+34 600 000 000' },
      { op: 'replace', path: '/phone', value: '+34 611 111 111' },
    ]);
  });
});
