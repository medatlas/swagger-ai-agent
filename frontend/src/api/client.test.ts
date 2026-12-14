import { describe, expect, it, vi } from 'vitest';
import { ApiClient } from './client';
import { ApiError, describeError } from './errors';
import type { ProgressEvent } from './types';

function streamResponse(body: string, init: ResponseInit = {}): Response {
  const encoder = new TextEncoder();
  const stream = new ReadableStream<Uint8Array>({
    start(controller) {
      // Deliver in two chunks that split an event, as a real network would.
      const middle = Math.floor(body.length / 2);
      controller.enqueue(encoder.encode(body.slice(0, middle)));
      controller.enqueue(encoder.encode(body.slice(middle)));
      controller.close();
    },
  });
  return new Response(stream, { status: 200, headers: { 'Content-Type': 'text/event-stream' }, ...init });
}

describe('ApiClient', () => {
  it('sends the current bearer token and parses JSON', async () => {
    const fetchMock = vi.fn<typeof fetch>(() => Promise.resolve(Response.json({ username: 'alice', tenant: 'acme', roles: [] })));
    let token = 'first';
    const client = new ApiClient('/api', () => token, fetchMock);

    await client.me();
    token = 'renewed';
    await client.me();

    const headers = fetchMock.mock.calls.map(([, init]) => new Headers(init?.headers).get('Authorization'));
    expect(headers).toEqual(['Bearer first', 'Bearer renewed']);
    expect(fetchMock.mock.calls[0]?.[0]).toBe('/api/v1/me');
  });

  it('turns problem details into ApiError with code and correlation id', async () => {
    const problem = { status: 503, detail: 'No model', code: 'MODEL_UNAVAILABLE', correlationId: 'abc-123' };
    const client = new ApiClient('/api', () => 't', vi.fn<typeof fetch>().mockResolvedValue(Response.json(problem, { status: 503 })));

    const error = await client.conversations().catch((e: unknown) => e);

    expect(error).toBeInstanceOf(ApiError);
    expect((error as ApiError).code).toBe('MODEL_UNAVAILABLE');
    expect(describeError(error)).toContain('abc-123');
  });

  it('streams progress events and resolves with the result', async () => {
    const body =
      'event:progress\ndata:{"stage":"RETRIEVING","message":""}\n\n' +
      'event:progress\ndata:{"stage":"CALLING_TOOL","message":"getOrder"}\n\n' +
      'event:result\ndata:{"conversationId":"c1","status":"ANSWERED","message":"Shipped","evidence":[],"toolCalls":1,"tokensUsed":10}\n\n';
    const client = new ApiClient('/api', () => 't', vi.fn<typeof fetch>().mockResolvedValue(streamResponse(body)));
    const progress: ProgressEvent[] = [];

    const outcome = await client.chat('Where is O-5001?', null, { onProgress: (e) => progress.push(e) });

    expect(progress.map((p) => p.stage)).toEqual(['RETRIEVING', 'CALLING_TOOL']);
    expect(outcome.message).toBe('Shipped');
  });

  it('rejects with the streamed error event', async () => {
    const body = 'event:error\ndata:{"status":429,"code":"QUOTA_EXCEEDED","detail":"Slow down"}\n\n';
    const client = new ApiClient('/api', () => 't', vi.fn<typeof fetch>().mockResolvedValue(streamResponse(body)));

    await expect(client.chat('hi', null, { onProgress: () => undefined })).rejects.toMatchObject({
      status: 429,
      code: 'QUOTA_EXCEEDED',
    });
  });

  it('fails clearly when the stream ends without a result', async () => {
    const client = new ApiClient('/api', () => 't', vi.fn<typeof fetch>().mockResolvedValue(streamResponse('event:progress\ndata:{}\n\n')));
    await expect(client.chat('hi', 'c1', { onProgress: () => undefined })).rejects.toBeInstanceOf(ApiError);
  });

  it('builds capability filters as query parameters', async () => {
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(Response.json([]));
    const client = new ApiClient('/api', () => undefined, fetchMock);

    await client.capabilities({ approvalState: 'PENDING_APPROVAL', serviceId: '' });

    expect(fetchMock.mock.calls[0]?.[0]).toBe('/api/v1/admin/capabilities?approvalState=PENDING_APPROVAL');
    expect(new Headers(fetchMock.mock.calls[0]?.[1]?.headers).has('Authorization')).toBe(false);
  });
});
