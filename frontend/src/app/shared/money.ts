import { formatCurrency, getCurrencySymbol } from '@angular/common';

// An amount in its currency for text built in code, such as a snack bar, written exactly as the
// currency pipe writes it in templates ({{ amount | currency: code }}): €1,234.50
export function formatMoney(amount: number, currency: string, locale: string): string {
  return formatCurrency(amount, locale, getCurrencySymbol(currency, 'wide', locale), currency);
}
