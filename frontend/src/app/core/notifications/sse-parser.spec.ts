import { parseSse, SSE_START, SseEvent, SseState } from './sse-parser';

// Feeds every chunk in turn, as the reader of a stream would, and collects what comes out
function parseAll(...chunks: string[]): SseEvent[] {
  let state: SseState = SSE_START;
  const events: SseEvent[] = [];
  for (const chunk of chunks) {
    const result = parseSse(state, chunk);
    state = result.state;
    events.push(...result.events);
  }
  return events;
}

describe('parseSse', () => {
  it('reads an event with a name and data', () => {
    expect(parseAll('event: connected\ndata: {}\n\n')).toEqual([{ event: 'connected', data: '{}' }]);
  });

  it('names an event without an event line "message"', () => {
    expect(parseAll('data: hi\n\n')).toEqual([{ event: 'message', data: 'hi' }]);
  });

  it('accepts CRLF line ends', () => {
    expect(parseAll('event: a\r\ndata: 1\r\n\r\n')).toEqual([{ event: 'a', data: '1' }]);
  });

  it('joins several data lines with a line feed', () => {
    expect(parseAll('data: one\ndata: two\n\n')).toEqual([{ event: 'message', data: 'one\ntwo' }]);
  });

  it('ignores comment lines such as the heartbeat', () => {
    expect(parseAll(':heartbeat\n\n', 'event: a\n:note\ndata: 1\n\n')).toEqual([
      { event: 'a', data: '1' },
    ]);
  });

  it('waits for the blank line before an event is complete', () => {
    expect(parseAll('event: a\ndata: 1\n')).toEqual([]);
  });

  it('puts together a line split between two chunks', () => {
    expect(parseAll('eve', 'nt: transfer-recei', 'ved\nda', 'ta: {"a":1}\n\n')).toEqual([
      { event: 'transfer-received', data: '{"a":1}' },
    ]);
  });

  it('puts together a CRLF split between two chunks', () => {
    expect(parseAll('event: a\r', '\ndata: 1\r\n\r', '\n')).toEqual([{ event: 'a', data: '1' }]);
  });

  it('reads several events from one chunk, in order', () => {
    expect(parseAll('event: a\ndata: 1\n\nevent: b\ndata: 2\n\n')).toEqual([
      { event: 'a', data: '1' },
      { event: 'b', data: '2' },
    ]);
  });

  it('does not carry the name of an event over to the next one', () => {
    expect(parseAll('event: a\ndata: 1\n\ndata: 2\n\n')).toEqual([
      { event: 'a', data: '1' },
      { event: 'message', data: '2' },
    ]);
  });

  it('skips the one space after the colon, and only that one', () => {
    expect(parseAll('data:  two\n\ndata:none\n\n')).toEqual([
      { event: 'message', data: ' two' },
      { event: 'message', data: 'none' },
    ]);
  });

  it('ignores fields it does not use and events without data', () => {
    expect(parseAll('id: 7\nretry: 100\n\nevent: empty\n\n')).toEqual([]);
  });
});
