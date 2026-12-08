import { HttpErrorResponse } from '@angular/common/http';

// The error body of the API (RFC 9457, application/problem+json). On a 400, errors maps each wrong
// field to its message
export interface ProblemDetail {
  readonly type?: string;
  readonly title?: string;
  readonly status?: number;
  readonly detail?: string;
  readonly instance?: string;
  readonly errors?: Readonly<Record<string, string>>;
}

// Read when a call fails, not when the file loads, so they come in the language of the app
const unreachable = () =>
  $localize`:@@problem.unreachable:IronVault cannot be reached right now. Check your connection and try again.`;
const unexpected = () =>
  $localize`:@@problem.unexpected:Something went wrong on our side. Try again in a moment.`;

// The problem body of a failed API call, or undefined when the answer was not a problem
export function problemOf(error: unknown): ProblemDetail | undefined {
  if (error instanceof HttpErrorResponse && error.error && typeof error.error === 'object') {
    return error.error as ProblemDetail;
  }
  return undefined;
}

// The sentence a page shows when a call fails: the API's own detail when there is one, never a stack
// trace, an HTML error page or a bare status code
export function problemMessage(error: unknown): string {
  if (error instanceof HttpErrorResponse && error.status === 0) {
    return unreachable();
  }
  const problem = problemOf(error);
  return problem?.detail || problem?.title || unexpected();
}
