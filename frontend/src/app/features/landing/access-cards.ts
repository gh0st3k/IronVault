import { Component } from '@angular/core';
import { IbanPipe } from '../../shared/iban-pipe';

interface Endpoint {
  method: string;
  path: string;
  status: string;
}

interface AccessCard {
  title: string;
  // Which small picture goes between the title and the snippet
  kind: 'mcp' | 'grpc' | 'api';
  // One entry per line of the snippet; a line starting with # is a comment, translated after the #
  lines: string[];
  // Only the card about the docs has a link
  docs?: boolean;
}

// "Built like a real bank": a paragraph on the left and, on the right, a row of tall cards that scrolls
// sideways with the browser's own scroll snapping. One card for each way into the bank besides the web app
@Component({
  selector: 'iv-access-cards',
  imports: [IbanPipe],
  templateUrl: './access-cards.html',
  styleUrl: './access-cards.scss',
})
export class AccessCards {
  // An IBAN that is not the agent's customer's: the answer to asking for its balance is a refusal
  protected readonly foreignIban = 'ES9699990001430000000005';

  // The contract of the gRPC service, as src/main/proto/bank.proto writes it
  protected readonly contract = [
    'service BankService {',
    '  rpc GetBalance(GetBalanceRequest)',
    '    returns (Balance);',
    '}',
  ];

  // Four endpoints of the README table, with the status of their normal answer
  protected readonly endpoints: Endpoint[] = [
    { method: 'POST', path: '/api/customers', status: '201' },
    { method: 'POST', path: '/api/auth/login', status: '200' },
    { method: 'GET', path: '/api/accounts/{iban}', status: '200' },
    { method: 'POST', path: '/api/accounts/{iban}/cards', status: '201' },
  ];

  protected readonly cards: AccessCard[] = [
    {
      title: $localize`:@@landing.developers.agents:Agents use the same rules`,
      kind: 'mcp',
      lines: [
        'tools/call get_balance',
        '# ' + $localize`:@@landing.developers.agentComment:an IBAN that is not the caller's`,
        '"isError": true',
      ],
    },
    {
      title: $localize`:@@landing.developers.grpc:Binary calls over gRPC`,
      kind: 'grpc',
      lines: [
        'grpcurl \\',
        '  -H "authorization: Bearer …" \\',
        '  …/BankService/GetBalance',
        '# ' + $localize`:@@landing.developers.grpcComment:another customer's IBAN`,
        'PermissionDenied',
      ],
    },
    {
      title: $localize`:@@landing.developers.api:Read the API`,
      kind: 'api',
      lines: ['GET /api/accounts/{iban}', 'API-Version: 2.0'],
      docs: true,
    },
  ];
}
