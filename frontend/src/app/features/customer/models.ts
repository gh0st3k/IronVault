// The customer records of the API, field by field (customer/dto in the backend)

export type DocumentType = 'DNI' | 'NIE' | 'PASSPORT';

export const DOCUMENT_TYPES: readonly DocumentType[] = ['DNI', 'NIE', 'PASSPORT'];

export const DOCUMENT_TYPE_LABELS: Readonly<Record<DocumentType, string>> = {
  DNI: $localize`:@@document.dni:DNI, Spanish identity card`,
  NIE: $localize`:@@document.nie:NIE, foreigner identity number`,
  PASSPORT: $localize`:@@document.passport:Passport`,
};

// The body of POST /api/customers. birthDate is an ISO date (yyyy-mm-dd); the second surname is the
// only optional field
export interface CustomerRequest {
  readonly documentType: DocumentType;
  readonly documentCountry: string;
  readonly documentNumber: string;
  readonly password: string;
  readonly confirmPassword: string;
  readonly firstName: string;
  readonly firstSurname: string;
  readonly secondSurname?: string;
  readonly email: string;
  readonly phone: string;
  readonly address: string;
  readonly birthDate: string;
}

// closedAt is null while the customer is active
export interface CustomerResponse {
  readonly id: number;
  readonly firstName: string;
  readonly closedAt: string | null;
}

// GET /api/customers/{id}: the customer's whole record, apart from the password. birthDate is an ISO
// date (yyyy-mm-dd); the second surname may be missing
export interface CustomerDetail {
  readonly id: number;
  readonly documentType: DocumentType;
  readonly documentCountry: string;
  readonly documentNumber: string;
  readonly firstName: string;
  readonly firstSurname: string;
  readonly secondSurname: string | null;
  readonly birthDate: string;
  readonly email: string;
  readonly phone: string;
  readonly address: string;
  readonly closedAt: string | null;
}

// The part of the record that PATCH /api/customers/{id} may change
export interface ContactDetails {
  readonly email: string;
  readonly phone: string;
  readonly address: string;
}

// One operation of a JSON Patch (RFC 6902): the two this app sends
export interface PatchOperation {
  readonly op: 'test' | 'replace';
  readonly path: '/email' | '/phone' | '/address';
  readonly value: string;
}
