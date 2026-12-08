import { CurrencyPipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import {
  afterNextRender,
  Component,
  computed,
  ElementRef,
  inject,
  Injector,
  linkedSignal,
  LOCALE_ID,
  signal,
  viewChild,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { form, FormField, FormRoot, maxLength, required, validate } from '@angular/forms/signals';
import { MatButton } from '@angular/material/button';
import { MatIcon } from '@angular/material/icon';
import { MatError, MatFormField, MatHint, MatInput, MatLabel } from '@angular/material/input';
import { MatProgressBar } from '@angular/material/progress-bar';
import { MatOption, MatSelect, MatSelectTrigger } from '@angular/material/select';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { map } from 'rxjs';
import { Session } from '../../core/auth/session';
import { reloadOnTransfer } from '../../core/notifications/reload-on-transfer';
import { AmountField } from '../../shared/amount-field';
import { ErrorSummary } from '../../shared/error-summary';
import { atMost } from '../../shared/form-messages';
import { IbanField, ibanProblem } from '../../shared/iban-field';
import { compactIban, IbanPipe } from '../../shared/iban-pipe';
import { LoadError } from '../../shared/load-error';
import { AccountApi } from '../account/account-api';
import { ACCOUNT_TYPE_LABELS, AccountResponse } from '../account/models';
import { amountRules, toAmount } from './amount';
import { TransferRequest, TransferResponse } from './models';
import { moneyProblem } from './money-problem';
import { TransactionApi } from './transaction-api';

interface TransferDetails {
  readonly fromIban: string;
  readonly toIban: string;
  readonly amount: string;
  readonly description: string;
}

const EMPTY: TransferDetails = { fromIban: '', toIban: '', amount: '', description: '' };

// /transfers/new?from=<iban>: a transfer in three steps, the details, a review and the result.
// The Idempotency-Key is made when the details are filled in and stays the same until they change or
// the transfer succeeds, so sending again after a lost answer never moves the money twice
@Component({
  selector: 'iv-transfer-form',
  imports: [
    AmountField,
    CurrencyPipe,
    ErrorSummary,
    FormField,
    FormRoot,
    IbanField,
    IbanPipe,
    LoadError,
    MatButton,
    MatError,
    MatFormField,
    MatHint,
    MatIcon,
    MatInput,
    MatLabel,
    MatOption,
    MatProgressBar,
    MatSelect,
    MatSelectTrigger,
    RouterLink,
  ],
  templateUrl: './transfer-form.html',
  styleUrl: './transfer-form.scss',
})
export class TransferForm {
  private readonly api = inject(TransactionApi);
  private readonly accountApi = inject(AccountApi);
  private readonly locale = inject(LOCALE_ID);
  private readonly injector = inject(Injector);
  private readonly stepHeading = viewChild<ElementRef<HTMLElement>>('stepHeading');
  private readonly summary = viewChild(ErrorSummary);
  protected readonly typeLabels = ACCOUNT_TYPE_LABELS;

  private readonly from = toSignal(
    inject(ActivatedRoute).queryParamMap.pipe(map((params) => params.get('from') ?? '')),
    { initialValue: '' },
  );
  private readonly session = inject(Session);
  private readonly customerId = computed(() => this.session.claims()?.sub);
  protected readonly accounts = this.accountApi.accountsOf(this.customerId);
  protected readonly active = computed(() =>
    this.accounts.hasValue() ? this.accounts.value().filter((a) => a.status === 'ACTIVE') : [],
  );

  // The details being typed. The account to send from starts as the one in the address, or the
  // first active one, and is kept while it is still active
  private readonly details = linkedSignal<
    { active: readonly AccountResponse[]; from: string },
    TransferDetails
  >({
    source: () => ({ active: this.active(), from: this.from() }),
    computation: ({ active, from }, previous) => {
      const current = previous?.value ?? EMPTY;
      if (active.some((account) => account.iban === current.fromIban)) {
        return current;
      }
      const start = active.find((account) => account.iban === from) ?? active[0];
      return { ...current, fromIban: start?.iban ?? '' };
    },
  });

  // A new key for every new set of details; the same one for every attempt to send the same details
  private readonly idempotencyKey = linkedSignal({
    source: this.details,
    computation: () => crypto.randomUUID(),
  });

  protected readonly transferForm = form(
    this.details,
    (path) => {
      required(path.fromIban, {
        message: $localize`:@@transfer.from.required:Choose the account to send from.`,
      });
      required(path.toIban, {
        message: $localize`:@@transfer.toIban.required:Enter the IBAN of the account that receives the money.`,
      });
      validate(path.toIban, ({ value, valueOf }) => {
        const problem = ibanProblem(value());
        if (problem) {
          return problem;
        }
        if (value() !== '' && compactIban(value()) === valueOf(path.fromIban)) {
          return {
            kind: 'same',
            message: $localize`:@@transfer.toIban.same:Choose an account other than the one you send from.`,
          };
        }
        return undefined;
      });
      amountRules(path.amount);
      maxLength(path.description, 255, { message: atMost(255) });
    },
    {
      submission: {
        action: async () => this.review(),
        onInvalid: () => this.showSummary(),
      },
    },
  );

  // Set by a refused Review: the summary on top lists what is left to fix until the review opens
  protected readonly attempted = signal(false);

  protected readonly step = signal<'edit' | 'review' | 'done'>('edit');
  protected readonly problem = signal('');
  protected readonly sending = signal(false);
  protected readonly sent = signal<TransferResponse | undefined>(undefined);
  // The account the money left, read again once the transfer is done: its balance is the API's
  protected readonly balanceAfter = this.accountApi.account(() => this.sent()?.fromIban);

  protected readonly fromAccount = computed(() =>
    this.active().find((account) => account.iban === this.details().fromIban),
  );
  protected readonly request = computed<TransferRequest>(() => {
    const { fromIban, toIban, amount, description } = this.details();
    return {
      fromIban,
      toIban: compactIban(toIban),
      amount: toAmount(amount),
      ...(description.trim() ? { description: description.trim() } : {}),
    };
  });

  constructor() {
    // The balances in the From list change when a transfer reaches any of the accounts
    reloadOnTransfer(
      () => (this.accounts.hasValue() ? this.accounts.value().map((account) => account.iban) : []),
      () => this.accounts.reload(),
    );
  }

  protected changeDetails(): void {
    this.problem.set('');
    this.showStep('edit');
  }

  protected async send(): Promise<void> {
    if (this.sending()) {
      return;
    }
    this.sending.set(true);
    this.problem.set('');
    try {
      const done = await this.api.transfer(this.request(), this.idempotencyKey());
      this.sent.set(done);
      this.showStep('done');
      this.idempotencyKey.set(crypto.randomUUID());
    } catch (error) {
      this.problem.set(moneyProblem(error, this.fromAccount()?.currency ?? '', this.locale));
      // No answer, a timeout or a server failure may still have moved the money: the review stays,
      // so Send tries again with the same key. A refusal of the API means the details must change
      if (error instanceof HttpErrorResponse && error.status >= 400 && error.status < 500) {
        this.showStep('edit');
      }
    } finally {
      this.sending.set(false);
    }
  }

  // The balances in the From list are the ones read before the last transfer: read them again
  protected startAgain(): void {
    this.accounts.reload();
    this.sent.set(undefined);
    this.details.set({ ...EMPTY, fromIban: this.details().fromIban });
    this.transferForm().reset();
    this.showStep('edit');
  }

  private review(): undefined {
    this.problem.set('');
    this.attempted.set(false);
    this.showStep('review');
    return undefined;
  }

  private showSummary(): void {
    this.attempted.set(true);
    afterNextRender(() => this.summary()?.focus(), { injector: this.injector });
  }

  // The focus follows the step, so a screen reader reads what changed: the heading of the review and
  // of the receipt, or the amount when the details are open again
  private showStep(step: 'edit' | 'review' | 'done'): void {
    this.step.set(step);
    afterNextRender(
      () =>
        step === 'edit'
          ? this.transferForm.amount().focusBoundControl()
          : this.stepHeading()?.nativeElement.focus(),
      { injector: this.injector },
    );
  }
}
