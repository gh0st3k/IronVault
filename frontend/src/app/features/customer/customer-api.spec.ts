import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { CustomerApi } from './customer-api';
import { CustomerRequest } from './models';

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
});
