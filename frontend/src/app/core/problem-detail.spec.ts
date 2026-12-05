import { HttpErrorResponse, HttpHeaders } from '@angular/common/http';
import { problemMessage } from './problem-detail';

function problemResponse(status: number, body: unknown): HttpErrorResponse {
  return new HttpErrorResponse({
    status,
    error: body,
    headers: new HttpHeaders({ 'Content-Type': 'application/problem+json' }),
    url: '/api/auth/login',
  });
}

describe('problemMessage', () => {
  it('shows the detail of an RFC 9457 problem from the API', () => {
    const error = problemResponse(401, {
      title: 'Authentication failed',
      status: 401,
      detail: 'Invalid email or password',
    });

    expect(problemMessage(error)).toBe('Invalid email or password');
  });

  it('falls back to the title when the problem has no detail', () => {
    const error = problemResponse(403, { title: 'Forbidden', status: 403 });

    expect(problemMessage(error)).toBe('Forbidden');
  });

  it('explains a network failure instead of showing status 0', () => {
    const error = new HttpErrorResponse({ status: 0, error: new ProgressEvent('error') });

    expect(problemMessage(error)).toBe(
      'IronVault cannot be reached right now. Check your connection and try again.',
    );
  });

  it('never shows a body that is not a problem, such as an HTML error page', () => {
    const error = problemResponse(502, '<html><body>Bad gateway</body></html>');

    expect(problemMessage(error)).toBe('Something went wrong on our side. Try again in a moment.');
  });

  it('gives the same plain message for an error that does not come from HTTP', () => {
    expect(problemMessage(new TypeError('x is undefined'))).toBe(
      'Something went wrong on our side. Try again in a moment.',
    );
  });
});
