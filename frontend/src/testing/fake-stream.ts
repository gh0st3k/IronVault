// For tests only: a fetch that serves Server-Sent Events streams the test controls. Each call to fetch
// makes one connection; the test pushes text into it, ends it or breaks it, and sees the headers sent

export class FakeConnection {
  private readonly chunks: Uint8Array[] = [];
  private waiting: { resolve: (r: ReadableStreamReadResult<Uint8Array>) => void; reject: (e: unknown) => void } | null = null;
  // True once the client gave up on the body, as response.body.cancel() does
  cancelled = false;
  private finished = false;
  private failure: unknown = null;

  constructor(
    readonly url: string,
    readonly headers: Record<string, string>,
    readonly signal: AbortSignal,
    readonly status: number,
  ) {
    signal.addEventListener('abort', () => this.fail(new DOMException('Aborted', 'AbortError')));
  }

  get authorization(): string | undefined {
    return this.headers['Authorization'];
  }

  // Text the server sends: events and comments, in any pieces
  push(text: string): void {
    this.chunks.push(new TextEncoder().encode(text));
    this.deliver();
  }

  // The server closes the stream
  end(): void {
    this.finished = true;
    this.deliver();
  }

  // The connection breaks
  fail(error: unknown): void {
    this.failure ??= error;
    this.deliver();
  }

  readonly body = {
    cancel: () => {
      this.cancelled = true;
      return Promise.resolve();
    },
    getReader: () => ({
      read: () =>
        new Promise<ReadableStreamReadResult<Uint8Array>>((resolve, reject) => {
          this.waiting = { resolve, reject };
          this.deliver();
        }),
      cancel: () => Promise.resolve(),
    }),
  };

  private deliver(): void {
    if (this.waiting === null) {
      return;
    }
    const { resolve, reject } = this.waiting;
    if (this.failure !== null) {
      this.waiting = null;
      reject(this.failure);
    } else if (this.chunks.length > 0) {
      this.waiting = null;
      resolve({ done: false, value: this.chunks.shift() as Uint8Array });
    } else if (this.finished) {
      this.waiting = null;
      resolve({ done: true, value: undefined });
    }
  }

  get ok(): boolean {
    return this.status >= 200 && this.status < 300;
  }
}

export class FakeStreams {
  readonly connections: FakeConnection[] = [];
  // The status of the next answers, in order; 200 when the list is empty
  private readonly statuses: number[] = [];

  answerNext(...statuses: number[]): void {
    this.statuses.push(...statuses);
  }

  get last(): FakeConnection {
    return this.connections[this.connections.length - 1];
  }

  readonly fetch = (url: string, init: RequestInit): Promise<Response> => {
    const connection = new FakeConnection(
      url,
      init.headers as Record<string, string>,
      init.signal as AbortSignal,
      this.statuses.shift() ?? 200,
    );
    this.connections.push(connection);
    return Promise.resolve(connection as unknown as Response);
  };
}

// Waits until the check stops throwing: the service works in promises, so a test lets them run
export async function eventually(check: () => void): Promise<void> {
  for (let attempt = 0; ; attempt++) {
    try {
      check();
      return;
    } catch (error) {
      if (attempt >= 50) {
        throw error;
      }
      await new Promise((resolve) => setTimeout(resolve));
    }
  }
}

// The text of a transfer-received or transfer-sent event, as the API sends it
export function transferEvent(
  kind: 'received' | 'sent',
  fromIban: string,
  toIban: string,
  amount = 25,
): string {
  const data = { transferId: 31, fromIban, toIban, amount, currency: 'EUR', completedAt: '2026-12-05T10:00:00Z' };
  return `event: transfer-${kind}\ndata: ${JSON.stringify(data)}\n\n`;
}
