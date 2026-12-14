import { describe, expect, it } from 'vitest';
import { SseParser } from './sse';

describe('SseParser', () => {
  it('parses named events with JSON data', () => {
    const parser = new SseParser();
    const messages = parser.push('event:progress\ndata:{"stage":"RETRIEVING"}\n\n');
    expect(messages).toEqual([{ event: 'progress', data: '{"stage":"RETRIEVING"}' }]);
  });

  it('handles events split across arbitrary chunk boundaries and CRLF', () => {
    const parser = new SseParser();
    const stream = 'event: result\r\ndata: {"a":\r\ndata: 1}\r\n\r\nevent:x\ndata:y\n\n';
    const received = [];
    for (const char of stream) {
      received.push(...parser.push(char));
    }
    expect(received).toEqual([
      { event: 'result', data: '{"a":\n1}' },
      { event: 'x', data: 'y' },
    ]);
  });

  it('ignores comments and defaults the event name', () => {
    const parser = new SseParser();
    expect(parser.push(': keep-alive\n\ndata: hi\n\n')).toEqual([{ event: 'message', data: 'hi' }]);
  });

  it('does not emit an incomplete event', () => {
    const parser = new SseParser();
    expect(parser.push('event: result\ndata: {}\n')).toEqual([]);
    expect(parser.push('\n')).toHaveLength(1);
  });
});
