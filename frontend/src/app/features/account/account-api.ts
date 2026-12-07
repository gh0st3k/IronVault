import { HttpClient, httpResource } from '@angular/common/http';
import { inject, Service } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { PageRequest, Paged } from '../../shared/paged';
import {
  AccountRequest,
  AccountResponse,
  AccountStatusRequest,
  CustomerSummary,
} from './models';

// The only place of the web app that knows the URLs of the accounts. Reads are httpResources, so a
// page gets loading, error and value as signals and reloads when its parameters change; they must be
// called where inject() works, such as a component's field initializers. Writes are promises
@Service()
export class AccountApi {
  private readonly http = inject(HttpClient);

  // Nothing is asked while customerId is undefined
  accountsOf(customerId: () => string | undefined) {
    return httpResource<AccountResponse[]>(() => {
      const id = customerId();
      return id === undefined ? undefined : `/api/customers/${encodeURIComponent(id)}/accounts`;
    });
  }

  account(iban: () => string | undefined) {
    return httpResource<AccountResponse>(() => {
      const value = iban();
      return value === undefined ? undefined : `/api/accounts/${encodeURIComponent(value)}`;
    });
  }

  // For the administrator only: the API answers 403 to anyone else
  customers(page: () => PageRequest) {
    return httpResource<Paged<CustomerSummary>>(() => ({
      url: '/api/customers',
      params: { page: page().page, size: page().size },
    }));
  }

  open(customerId: string, request: AccountRequest): Promise<AccountResponse> {
    return firstValueFrom(
      this.http.post<AccountResponse>(
        `/api/customers/${encodeURIComponent(customerId)}/accounts`,
        request,
      ),
    );
  }

  // 204 when closed; a balance that is not zero is a 409 with the reason in its detail
  async close(iban: string): Promise<void> {
    await firstValueFrom(this.http.delete<void>(`/api/accounts/${encodeURIComponent(iban)}`));
  }

  // For the administrator only: freezes an account or makes it active again. PUT of the whole new
  // status, so sending it twice changes nothing. A closed account is a 409: closing is final
  changeStatus(iban: string, status: AccountStatusRequest['status']): Promise<AccountResponse> {
    const body: AccountStatusRequest = { status };
    return firstValueFrom(
      this.http.put<AccountResponse>(`/api/accounts/${encodeURIComponent(iban)}/status`, body),
    );
  }
}
