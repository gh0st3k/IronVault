import { Component, computed, inject } from '@angular/core';
import { MatProgressBar } from '@angular/material/progress-bar';
import { Session } from '../../core/auth/session';
import { LoadError } from '../../shared/load-error';
import { AccountApi } from './account-api';
import { AccountTable } from './account-table';

// /accounts for a customer: the accounts of whoever is logged in (sub in the token is the customer id)
@Component({
  selector: 'iv-account-list',
  imports: [AccountTable, LoadError, MatProgressBar],
  templateUrl: './account-list.html',
  styleUrl: './account-list.scss',
})
export class AccountList {
  private readonly session = inject(Session);

  private readonly customerId = computed(() => this.session.claims()?.sub);
  protected readonly accounts = inject(AccountApi).accountsOf(this.customerId);
}
