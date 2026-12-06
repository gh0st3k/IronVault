import { HttpClient } from '@angular/common/http';
import { inject, Service } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { StatementResponse } from './models';

// The only place of the web app that knows the URLs of the monthly statements. The bank builds a
// statement in the background, so asking for one answers at once, still PENDING, and the page reads it
// again by its id until it is READY
@Service()
export class StatementApi {
  private readonly http = inject(HttpClient);

  // 202 Accepted: the month travels in the query, the request has no body
  request(iban: string, month: string): Promise<StatementResponse> {
    return firstValueFrom(
      this.http.post<StatementResponse>(
        `/api/accounts/${encodeURIComponent(iban)}/statements`,
        null,
        { params: { month } },
      ),
    );
  }

  get(id: number): Promise<StatementResponse> {
    return firstValueFrom(this.http.get<StatementResponse>(`/api/statements/${id}`));
  }
}
