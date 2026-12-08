import { problemMessage, problemOf } from '../../core/problem-detail';
import { formatMoney } from '../../shared/money';

// The sentence a money form shows when the API refuses a movement. "Insufficient funds" (422) carries
// the balance of the account as an extra member of the problem, so the user sees how much there is
// without another request. A balance is never shown without its currency
export function moneyProblem(error: unknown, currency: string, locale: string): string {
  const message = problemMessage(error);
  const balance = (problemOf(error) as { balance?: unknown } | undefined)?.balance;
  if (typeof balance !== 'number' || !currency) {
    return message;
  }
  const money = formatMoney(balance, currency, locale);
  const note = $localize`:@@amount.problemBalance:Balance: ${money}:balance:.`;
  return `${message.replace(/\.$/, '')}. ${note}`;
}
