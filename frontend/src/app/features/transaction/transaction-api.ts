import { HttpClient, httpResource } from '@angular/common/http';
import { inject, Service } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { Paged } from '../../shared/paged';
import {
  FeedQuery,
  HistoryQuery,
  MovementRequest,
  TransactionFeed,
  TransactionResponse,
  TransferRequest,
  TransferResponse,
} from './models';

// A movement that gets no answer in this time fails like a lost connection, so the user can send it
// again with the same Idempotency-Key instead of waiting for ever
const MOVE_TIMEOUT_MS = 20_000;

// The only place of the web app that knows the URLs of the money movements. Reads are resources that
// follow the signals they are given; writes are promises that reject with the HttpErrorResponse, so
// the forms can show the problem detail of the API
@Service()
export class TransactionApi {
  private readonly http = inject(HttpClient);

  // Numbered pages of the history, newest first. Empty filters stay out of the address
  history(query: () => HistoryQuery | undefined) {
    return httpResource<Paged<TransactionResponse>>(() => {
      const current = query();
      if (current === undefined) {
        return undefined;
      }
      const { iban, page, size, type, description } = current;
      return {
        url: `/api/accounts/${encodeURIComponent(iban)}/transactions`,
        params: { page, size, ...(type ? { type } : {}), ...(description ? { description } : {}) },
      };
    });
  }

  feed(query: () => FeedQuery | undefined) {
    return httpResource<TransactionFeed>(() => {
      const current = query();
      if (current === undefined) {
        return undefined;
      }
      const { iban, limit, cursor } = current;
      return {
        url: `/api/accounts/${encodeURIComponent(iban)}/transactions/feed`,
        params: { limit, ...(cursor === undefined ? {} : { cursor }) },
      };
    });
  }

  // The newest page, read once with no cursor: a refresh merges it into the rows already on screen
  latest(iban: string, limit: number): Promise<TransactionFeed> {
    return firstValueFrom(
      this.http.get<TransactionFeed>(
        `/api/accounts/${encodeURIComponent(iban)}/transactions/feed`,
        {
          params: { limit },
        },
      ),
    );
  }

  // The same key with the same deposit or withdrawal returns the movement already made (#374)
  deposit(
    iban: string,
    movement: MovementRequest,
    idempotencyKey: string,
  ): Promise<TransactionResponse> {
    return this.move(iban, 'deposits', movement, idempotencyKey);
  }

  // A withdrawal larger than the balance is a 422 whose problem carries the current balance
  withdraw(
    iban: string,
    movement: MovementRequest,
    idempotencyKey: string,
  ): Promise<TransactionResponse> {
    return this.move(iban, 'withdrawals', movement, idempotencyKey);
  }

  // The same key with the same transfer returns the transfer already made and moves nothing again
  transfer(transfer: TransferRequest, idempotencyKey: string): Promise<TransferResponse> {
    return firstValueFrom(
      this.http.post<TransferResponse>('/api/transfers', transfer, {
        headers: { 'Idempotency-Key': idempotencyKey },
        timeout: MOVE_TIMEOUT_MS,
      }),
    );
  }

  private move(
    iban: string,
    path: 'deposits' | 'withdrawals',
    movement: MovementRequest,
    idempotencyKey: string,
  ): Promise<TransactionResponse> {
    return firstValueFrom(
      this.http.post<TransactionResponse>(
        `/api/accounts/${encodeURIComponent(iban)}/${path}`,
        movement,
        { headers: { 'Idempotency-Key': idempotencyKey }, timeout: MOVE_TIMEOUT_MS },
      ),
    );
  }
}
