// The customer records of the API, field by field (customer/dto in the backend)

export type DocumentType = 'DNI' | 'NIE' | 'PASSPORT';

export const DOCUMENT_TYPES: readonly DocumentType[] = ['DNI', 'NIE', 'PASSPORT'];

export const DOCUMENT_TYPE_LABELS: Readonly<Record<DocumentType, string>> = {
  DNI: 'DNI, Spanish identity card',
  NIE: 'NIE, foreigner identity number',
  PASSPORT: 'Passport',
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
