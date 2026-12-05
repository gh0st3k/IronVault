import { HttpClient } from '@angular/common/http';
import { inject, Service } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { MovementRequest, TransactionResponse, TransferRequest, TransferResponse } from './models';

// A transfer that gets no answer in this time fails like a lost connection, so the user can send it
// again with the same Idempotency-Key instead of waiting for ever
const TRANSFER_TIMEOUT_MS = 20_000;

// The only place of the web app that knows the URLs of the money movements. Writes are promises that
// reject with the HttpErrorResponse, so the forms can show the problem detail of the API
@Service()
export class TransactionApi {
  private readonly http = inject(HttpClient);

  deposit(iban: string, movement: MovementRequest): Promise<TransactionResponse> {
    return this.move(iban, 'deposits', movement);
  }

  // A withdrawal larger than the balance is a 422 whose problem carries the current balance
  withdraw(iban: string, movement: MovementRequest): Promise<TransactionResponse> {
    return this.move(iban, 'withdrawals', movement);
  }

  // The same key with the same transfer returns the transfer already made and moves nothing again
  transfer(transfer: TransferRequest, idempotencyKey: string): Promise<TransferResponse> {
    return firstValueFrom(
      this.http.post<TransferResponse>('/api/transfers', transfer, {
        headers: { 'Idempotency-Key': idempotencyKey },
        timeout: TRANSFER_TIMEOUT_MS,
      }),
    );
  }

  private move(
    iban: string,
    path: 'deposits' | 'withdrawals',
    movement: MovementRequest,
  ): Promise<TransactionResponse> {
    return firstValueFrom(
      this.http.post<TransactionResponse>(
        `/api/accounts/${encodeURIComponent(iban)}/${path}`,
        movement,
      ),
    );
  }
}
