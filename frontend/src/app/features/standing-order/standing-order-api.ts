import { HttpClient, httpResource } from '@angular/common/http';
import { inject, Service } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { StandingOrderRequest, StandingOrderResponse } from './models';

// The only place of the web app that knows the URLs of the standing orders. Orders are read and set up
// under their account, and cancelled by their own id. The bank pays them on its own (@Scheduled): the
// web app never asks for a payment, it only reads how the last one went
@Service()
export class StandingOrderApi {
  private readonly http = inject(HttpClient);

  // The active orders of one account, as a resource; it must be called where inject() works.
  // Nothing is asked while the IBAN is undefined
  ordersOf(iban: () => string | undefined) {
    return httpResource<StandingOrderResponse[]>(() => {
      const value = iban();
      return value === undefined
        ? undefined
        : `/api/accounts/${encodeURIComponent(value)}/standing-orders`;
    });
  }

  // 201 Created with the order. A 400 names the field that is wrong, a 409 says the account is closed
  create(iban: string, request: StandingOrderRequest): Promise<StandingOrderResponse> {
    return firstValueFrom(
      this.http.post<StandingOrderResponse>(
        `/api/accounts/${encodeURIComponent(iban)}/standing-orders`,
        request,
      ),
    );
  }

  // 204, also when the order was already cancelled
  cancel(id: number): Promise<void> {
    return firstValueFrom(this.http.delete<void>(`/api/standing-orders/${id}`));
  }
}
