import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatIcon } from '@angular/material/icon';
import { MatProgressBar } from '@angular/material/progress-bar';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { map } from 'rxjs';
import { IbanPipe } from '../../shared/iban-pipe';
import { LoadError } from '../../shared/load-error';
import { AccountApi } from './account-api';
import { ACCOUNT_STATUS_LABELS, ACCOUNT_TYPE_LABELS } from './models';

// /accounts/:iban: one account, with what it holds and what can be done with it
@Component({
  selector: 'iv-account-detail',
  imports: [CurrencyPipe, DatePipe, IbanPipe, LoadError, MatIcon, MatProgressBar, RouterLink],
  templateUrl: './account-detail.html',
  styleUrl: './account-detail.scss',
})
export class AccountDetail {
  protected readonly iban = toSignal(
    inject(ActivatedRoute).paramMap.pipe(map((params) => params.get('iban') ?? undefined)),
  );
  protected readonly account = inject(AccountApi).account(this.iban);

  protected readonly typeLabels = ACCOUNT_TYPE_LABELS;
  protected readonly statusLabels = ACCOUNT_STATUS_LABELS;
}
