import { Component } from '@angular/core';

interface AccessCard {
  title: string;
  // One entry per line of the snippet; a line starting with # is a comment
  lines: string[];
  // Only the card about the docs has a link
  docs?: boolean;
}

// "Built like a real bank": a paragraph on the left and, on the right, a row of tall cards that scrolls
// sideways with the browser's own scroll snapping. One card for each way into the bank besides the web app
@Component({
  selector: 'iv-access-cards',
  templateUrl: './access-cards.html',
  styleUrl: './access-cards.scss',
})
export class AccessCards {
  protected readonly cards: AccessCard[] = [
    {
      title: 'Agents use the same rules',
      lines: ['tools/call get_balance', "# an IBAN that is not the caller's", '"isError": true'],
    },
    {
      title: 'Binary calls over gRPC',
      lines: [
        'grpcurl \\',
        '  -H "authorization: Bearer …" \\',
        '  …/BankService/GetBalance',
        "# another customer's IBAN",
        'PermissionDenied',
      ],
    },
    {
      title: 'Read the API',
      lines: ['GET /api/accounts/{iban}', 'API-Version: 2.0'],
      docs: true,
    },
  ];
}
