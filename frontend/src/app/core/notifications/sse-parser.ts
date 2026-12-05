// A Server-Sent Events stream is text: lines of "field: value", an event ends with a blank line, and
// a line that starts with ":" is a comment (the heartbeat of the API). EventSource would read it for
// us, but it cannot send the Authorization header, so the stream is read with fetch and parsed here

export interface SseEvent {
  readonly event: string;
  readonly data: string;
}

// What is known between two chunks: the line cut by the end of the chunk, and the event being read
export interface SseState {
  readonly tail: string;
  readonly event: string;
  readonly data: readonly string[];
}

export const SSE_START: SseState = { tail: '', event: '', data: [] };

// A chunk may end in the middle of a line or of an event, so the state it leaves is given back to
// parse the next chunk. A pure function: the same state and chunk always give the same result
export function parseSse(
  state: SseState,
  chunk: string,
): { readonly state: SseState; readonly events: readonly SseEvent[] } {
  const lines = (state.tail + chunk).split('\n');
  // The last piece has no line feed yet: it may be the half of a line, or the CR of a CRLF
  const tail = lines.pop() ?? '';
  let { event, data } = state;
  const events: SseEvent[] = [];

  for (const raw of lines) {
    const line = raw.endsWith('\r') ? raw.slice(0, -1) : raw;
    if (line === '') {
      // An event without data lines is not delivered, as in the specification
      if (data.length > 0) {
        events.push({ event: event || 'message', data: data.join('\n') });
      }
      event = '';
      data = [];
    } else if (!line.startsWith(':')) {
      const colon = line.indexOf(':');
      const field = colon === -1 ? line : line.slice(0, colon);
      let value = colon === -1 ? '' : line.slice(colon + 1);
      if (value.startsWith(' ')) {
        value = value.slice(1);
      }
      if (field === 'event') {
        event = value;
      } else if (field === 'data') {
        data = [...data, value];
      }
    }
  }
  return { state: { tail, event, data }, events };
}
