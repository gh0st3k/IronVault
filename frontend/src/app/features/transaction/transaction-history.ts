import { Component, computed, inject, linkedSignal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { debounce, form, FormField } from '@angular/forms/signals';
import { MatButton } from '@angular/material/button';
import { MatFormField, MatInput, MatLabel } from '@angular/material/input';
import { MatPaginator, PageEvent } from '@angular/material/paginator';
import { MatProgressBar } from '@angular/material/progress-bar';
import { MatOption, MatSelect } from '@angular/material/select';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { map } from 'rxjs';
import { Session } from '../../core/auth/session';
import { reloadOnTransfer } from '../../core/notifications/reload-on-transfer';
import { IbanPipe } from '../../shared/iban-pipe';
import { LoadError } from '../../shared/load-error';
import { PageRequest, Paged } from '../../shared/paged';
import { AccountApi } from '../account/account-api';
import { ACCOUNT_STATUS_LABELS, AccountResponse } from '../account/models';
import { TRANSACTION_TYPE_LABELS, TransactionResponse, TransactionType } from './models';
import { MovementTable } from './movement-table';
import { TransactionApi } from './transaction-api';

interface HistoryFilters {
  readonly iban: string;
  // An empty type shows every type
  readonly type: TransactionType | '';
  readonly description: string;
}

// The types a customer filters by; automated payments are not offered yet
const FILTER_TYPES: readonly TransactionType[] = [
  'DEPOSIT',
  'WITHDRAWAL',
  'TRANSFER_IN',
  'TRANSFER_OUT',
  'CARD_PAYMENT',
];

// /transactions?iban=<iban>: the whole history of one account in numbered pages, newest first
@Component({
  selector: 'iv-transaction-history',
  imports: [
    FormField,
    IbanPipe,
    LoadError,
    MatButton,
    MatFormField,
    MatInput,
    MatLabel,
    MatOption,
    MatPaginator,
    MatProgressBar,
    MatSelect,
    MovementTable,
    RouterLink,
  ],
  templateUrl: './transaction-history.html',
  styleUrl: './transaction-history.scss',
})
export class TransactionHistory {
  private readonly api = inject(TransactionApi);
  private readonly session = inject(Session);

  private readonly wanted = toSignal(
    inject(ActivatedRoute).queryParamMap.pipe(map((params) => params.get('iban') ?? '')),
    { initialValue: '' },
  );
  protected readonly accounts = inject(AccountApi).accountsOf(
    computed(() => this.session.claims()?.sub),
  );
  protected readonly statusLabels = ACCOUNT_STATUS_LABELS;
  protected readonly types = FILTER_TYPES.map((type) => ({
    type,
    label: TRANSACTION_TYPE_LABELS[type],
  }));

  // What the user is looking at. The account starts as the one in the address, or else the first
  // active one, since a closed account rarely has anything new; the other filters start empty
  private readonly filters = linkedSignal<
    { accounts: readonly AccountResponse[]; wanted: string },
    HistoryFilters
  >({
    source: () => ({
      accounts: this.accounts.hasValue() ? this.accounts.value() : [],
      wanted: this.wanted(),
    }),
    computation: ({ accounts, wanted }, previous) => {
      // Reading the accounts again, after a transfer, must not undo the account the customer chose;
      // a new address does
      const kept =
        previous?.source.wanted === wanted
          ? accounts.find((account) => account.iban === previous.value.iban)?.iban
          : undefined;
      const iban =
        kept ??
        accounts.find((account) => account.iban === wanted)?.iban ??
        accounts.find((account) => account.status === 'ACTIVE')?.iban ??
        accounts[0]?.iban ??
        '';
      // The same account: the same filters, so the history is not asked for twice
      if (previous !== undefined && previous.value.iban === iban) {
        return previous.value;
      }
      return {
        type: previous?.value.type ?? '',
        description: previous?.value.description ?? '',
        iban,
      };
    },
  });
  // Whether the empty page means "nothing matches" or "nothing yet"
  protected readonly filtered = computed(() => {
    const { type, description } = this.filters();
    return type !== '' || description.trim() !== '';
  });
  // The description reaches the filters 300 ms after the last key, so typing a word is one request
  protected readonly filterForm = form(this.filters, (path) => debounce(path.description, 300));

  protected readonly pageSizes = [10, 20, 50];
  // Any change of what is shown starts again from the first page, keeping the page size
  private readonly pageRequest = linkedSignal<HistoryFilters, PageRequest>({
    source: this.filters,
    computation: (_, previous) => ({ page: 0, size: previous?.value.size ?? 20 }),
  });

  protected readonly history = this.api.history(() => {
    const { iban, type, description } = this.filters();
    if (!iban) {
      return undefined;
    }
    return {
      iban,
      ...this.pageRequest(),
      type: type || undefined,
      description: description.trim() || undefined,
    };
  });
  // The page on screen: kept while the next one of the same account loads, so the rows and the
  // paginator stay in place. Another account starts empty: its rows are not the old ones
  protected readonly shown = linkedSignal<
    { iban: string; page: Paged<TransactionResponse> | undefined },
    Paged<TransactionResponse> | undefined
  >({
    source: () => ({
      iban: this.filters().iban,
      page: this.history.hasValue() ? this.history.value() : undefined,
    }),
    computation: ({ iban, page }, previous) =>
      page ?? (previous?.source.iban === iban ? previous.value : undefined),
  });

  constructor() {
    // A transfer on the account shown adds a movement and changes its balance in the list
    reloadOnTransfer(
      () => [this.filters().iban],
      () => {
        this.history.reload();
        this.accounts.reload();
      },
    );
  }

  protected turnPage(event: PageEvent): void {
    this.pageRequest.set({ page: event.pageIndex, size: event.pageSize });
  }
}
