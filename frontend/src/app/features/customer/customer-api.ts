import { HttpClient } from '@angular/common/http';
import { inject, Service } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { CustomerRequest, CustomerResponse } from './models';

// The only place of the web app that knows the URLs of the customers
@Service()
export class CustomerApi {
  private readonly http = inject(HttpClient);

  // Open to anyone: registering is how a visitor becomes a customer. Rejects with the
  // HttpErrorResponse, whose problem lists the wrong fields on a 400
  register(request: CustomerRequest): Promise<CustomerResponse> {
    return firstValueFrom(this.http.post<CustomerResponse>('/api/customers', request));
  }
}
