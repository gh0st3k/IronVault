import { HttpClient, httpResource } from '@angular/common/http';
import { inject, Service } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { CardResponse, CardStatus, CardStatusRequest, DailyLimitResponse } from './models';

// The only place of the web app that knows the URLs of the cards. Cards are read and issued under
// their account, and changed by their own id. The owner of the account or an administrator may do it
@Service()
export class CardApi {
  private readonly http = inject(HttpClient);

  // As a resource, for a page that shows one account; it must be called where inject() works.
  // Nothing is asked while the IBAN is undefined
  cardsOf(iban: () => string | undefined) {
    return httpResource<CardResponse[]>(() => {
      const value = iban();
      return value === undefined ? undefined : `/api/accounts/${encodeURIComponent(value)}/cards`;
    });
  }

  // One card by its id, as a resource for its page. A 404 when it does not exist or is not the user's
  get(id: () => number | undefined) {
    return httpResource<CardResponse>(() => {
      const value = id();
      return value === undefined ? undefined : `/api/cards/${value}`;
    });
  }

  // What the card paid today and what is left of its limit. Any status answers
  dailyLimit(id: () => number | undefined) {
    return httpResource<DailyLimitResponse>(() => {
      const value = id();
      return value === undefined ? undefined : `/api/cards/${value}/daily-limit`;
    });
  }

  // As a promise, for a page that reads the cards of several accounts at once
  listOf(iban: string): Promise<CardResponse[]> {
    return firstValueFrom(
      this.http.get<CardResponse[]>(`/api/accounts/${encodeURIComponent(iban)}/cards`),
    );
  }

  // No body: the server decides the number, the expiry and the limit. A 409 when the account is not
  // active, with the reason in its detail
  issue(iban: string): Promise<CardResponse> {
    return firstValueFrom(
      this.http.post<CardResponse>(`/api/accounts/${encodeURIComponent(iban)}/cards`, null),
    );
  }

  // PUT of the whole new status. A 409 when the card is cancelled, which is final
  changeStatus(id: number, status: CardStatus): Promise<CardResponse> {
    const body: CardStatusRequest = { status };
    return firstValueFrom(this.http.put<CardResponse>(`/api/cards/${id}/status`, body));
  }
}
