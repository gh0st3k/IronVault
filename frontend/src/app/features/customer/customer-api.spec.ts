import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { CustomerApi } from './customer-api';
import { ApplicationRef } from '@angular/core';
import { CustomerDetail, CustomerRequest, PatchOperation } from './models';

const REQUEST: CustomerRequest = {
  documentType: 'DNI',
  documentCountry: 'ES',
  documentNumber: '12345678Z',
  password: 'CorrectHorse42!',
  confirmPassword: 'CorrectHorse42!',
  firstName: 'Ana',
  firstSurname: 'Souto',
  email: 'ana@example.com',
  phone: '+34 600 000 000',
  address: 'Rúa do Vilar 1, Santiago',
  birthDate: '1990-05-17',
};

describe('CustomerApi', () => {
  it('registers a customer with every field of the form', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const backend = TestBed.inject(HttpTestingController);

    const registered = TestBed.inject(CustomerApi).register(REQUEST);

    const request = backend.expectOne('/api/customers');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual(REQUEST);
    request.flush({ id: 7, firstName: 'Ana', closedAt: null }, { status: 201, statusText: 'Created' });
    await expect(registered).resolves.toEqual({ id: 7, firstName: 'Ana', closedAt: null });
    backend.verify();
  });

  describe('the record of a customer', () => {
    const DETAIL: CustomerDetail = {
      id: 7,
      documentType: 'DNI',
      documentCountry: 'ES',
      documentNumber: '12345678Z',
      firstName: 'Ana',
      firstSurname: 'Souto',
      secondSurname: null,
      birthDate: '1990-05-17',
      email: 'ana@example.com',
      phone: '+34 600 000 000',
      address: 'Rúa do Vilar 1',
      closedAt: null,
    };
    let api: CustomerApi;
    let backend: HttpTestingController;

    beforeEach(() => {
      TestBed.configureTestingModule({
        providers: [provideHttpClient(), provideHttpClientTesting()],
      });
      api = TestBed.inject(CustomerApi);
      backend = TestBed.inject(HttpTestingController);
    });

    afterEach(() => backend.verify());

    it('reads it as a resource, and nothing while there is no id', async () => {
      const id = signal<string | undefined>(undefined);
      const customer = TestBed.runInInjectionContext(() => api.customer(id));
      TestBed.tick();
      backend.expectNone(() => true);

      id.set('7');
      TestBed.tick();
      backend.expectOne('/api/customers/7').flush(DETAIL);
      await TestBed.inject(ApplicationRef).whenStable();

      expect(customer.value()).toEqual(DETAIL);
    });

    it('patches it with application/json-patch+json', async () => {
      const operations: PatchOperation[] = [
        { op: 'test', path: '/email', value: 'ana@example.com' },
        { op: 'replace', path: '/email', value: 'new@example.com' },
      ];

      const patched = api.patch('7', operations);

      const request = backend.expectOne('/api/customers/7');
      expect(request.request.method).toBe('PATCH');
      expect(request.request.headers.get('Content-Type')).toBe('application/json-patch+json');
      expect(request.request.body).toEqual(operations);
      request.flush(null, { status: 204, statusText: 'No Content' });
      await expect(patched).resolves.toBeUndefined();
    });

    it('closes it with a DELETE', async () => {
      const closed = api.close('7');

      const request = backend.expectOne('/api/customers/7');
      expect(request.request.method).toBe('DELETE');
      request.flush(null, { status: 204, statusText: 'No Content' });
      await expect(closed).resolves.toBeUndefined();
    });
  });
});
