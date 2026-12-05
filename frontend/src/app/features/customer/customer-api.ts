import { HttpClient, httpResource } from '@angular/common/http';
import { inject, Service } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { CustomerDetail, CustomerRequest, CustomerResponse, PatchOperation } from './models';

const JSON_PATCH = 'application/json-patch+json';

// The only place of the web app that knows the URLs of the customers
@Service()
export class CustomerApi {
  private readonly http = inject(HttpClient);

  // Open to anyone: registering is how a visitor becomes a customer. Rejects with the
  // HttpErrorResponse, whose problem lists the wrong fields on a 400
  register(request: CustomerRequest): Promise<CustomerResponse> {
    return firstValueFrom(this.http.post<CustomerResponse>('/api/customers', request));
  }

  // The whole record of one customer, for the customer or an administrator. As a resource: it must be
  // called where inject() works, and nothing is asked while the id is undefined
  customer(id: () => string | undefined) {
    return httpResource<CustomerDetail>(() => {
      const value = id();
      return value === undefined ? undefined : `/api/customers/${encodeURIComponent(value)}`;
    });
  }

  // A JSON Patch (RFC 6902) on the contact details, 204 when it is applied. A 409 when a test
  // operation fails, the email is taken or the customer is closed; a 422 for any other path
  async patch(id: string, operations: readonly PatchOperation[]): Promise<void> {
    await firstValueFrom(
      this.http.patch<void>(`/api/customers/${encodeURIComponent(id)}`, operations, {
        headers: { 'Content-Type': JSON_PATCH },
      }),
    );
  }

  // Closes the customer and keeps the record. 204; a 409 while the customer still has open accounts
  async close(id: string): Promise<void> {
    await firstValueFrom(this.http.delete<void>(`/api/customers/${encodeURIComponent(id)}`));
  }
}
