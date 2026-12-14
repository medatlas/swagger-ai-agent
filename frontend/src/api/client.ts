import { ApiError, toApiError } from './errors';
import { SseParser } from './sse';
import type {
  Capability,
  CapabilityFilter,
  CapabilityVersion,
  ChatOutcome,
  ConversationSummary,
  ConversationView,
  IngestionRun,
  Me,
  ProgressEvent,
  Problem,
  ServiceRequest,
  ServiceResponse,
} from './types';

/** Returns the current access token; asked before every request so renewed tokens are used immediately. */
export type TokenSource = () => string | undefined | Promise<string | undefined>;

export interface StreamHandlers {
  onProgress: (event: ProgressEvent) => void;
  signal?: AbortSignal;
}

/**
 * Typed client for the backend API. Each call sends the user's access token; the backend relays it to
 * downstream services, so the agent can never see more than the signed-in user.
 */
export class ApiClient {
  private readonly baseUrl: string;
  private readonly getToken: TokenSource;
  private readonly fetchImpl: typeof fetch;

  constructor(baseUrl: string, getToken: TokenSource, fetchImpl: typeof fetch = fetch.bind(window)) {
    this.baseUrl = baseUrl;
    this.getToken = getToken;
    this.fetchImpl = fetchImpl;
  }

  // ------------------------------------------------------------------ chat

  me(): Promise<Me> {
    return this.request('/v1/me');
  }

  conversations(): Promise<ConversationSummary[]> {
    return this.request('/v1/conversations');
  }

  conversation(id: string): Promise<ConversationView> {
    return this.request(`/v1/conversations/${encodeURIComponent(id)}`);
  }

  /** Sends a message and streams progress; resolves with the final outcome. */
  async chat(message: string, conversationId: string | null, handlers: StreamHandlers): Promise<ChatOutcome> {
    const response = await this.fetchImpl(this.url('/v1/chat/stream'), {
      method: 'POST',
      headers: await this.headers({ 'Content-Type': 'application/json', Accept: 'text/event-stream' }),
      body: JSON.stringify({ conversationId, message }),
      ...(handlers.signal ? { signal: handlers.signal } : {}),
    });
    if (!response.ok || !response.body) {
      throw await toApiError(response);
    }
    const reader = response.body.pipeThrough(new TextDecoderStream()).getReader();
    const parser = new SseParser();
    for (;;) {
      const { value, done } = await reader.read();
      if (done) {
        break;
      }
      for (const message of parser.push(value)) {
        switch (message.event) {
          case 'progress':
            handlers.onProgress(JSON.parse(message.data) as ProgressEvent);
            break;
          case 'result':
            await reader.cancel();
            return JSON.parse(message.data) as ChatOutcome;
          case 'error': {
            await reader.cancel();
            const problem = JSON.parse(message.data) as Problem;
            throw new ApiError(problem.status ?? 500, problem);
          }
          default:
            break;
        }
      }
    }
    throw new ApiError(502, { detail: 'The response stream ended before an answer arrived.' });
  }

  // ------------------------------------------------------------------ admin: services

  services(): Promise<ServiceResponse[]> {
    return this.request('/v1/admin/services');
  }

  registerService(service: ServiceRequest): Promise<ServiceResponse> {
    return this.request('/v1/admin/services', { method: 'POST', body: service });
  }

  updateService(service: ServiceRequest): Promise<ServiceResponse> {
    return this.request(`/v1/admin/services/${encodeURIComponent(service.id)}`, { method: 'PUT', body: service });
  }

  ingest(serviceId: string): Promise<IngestionRun> {
    return this.request(`/v1/admin/services/${encodeURIComponent(serviceId)}/ingestions`, { method: 'POST' });
  }

  ingestionRuns(serviceId: string): Promise<IngestionRun[]> {
    return this.request(`/v1/admin/services/${encodeURIComponent(serviceId)}/ingestions?limit=10`);
  }

  // ------------------------------------------------------------------ admin: capabilities

  capabilities(filter: CapabilityFilter = {}): Promise<Capability[]> {
    const params = new URLSearchParams();
    for (const [key, value] of Object.entries(filter)) {
      if (typeof value === 'string' && value) {
        params.set(key, value);
      }
    }
    const query = params.toString();
    return this.request(`/v1/admin/capabilities${query ? `?${query}` : ''}`);
  }

  capabilityVersions(id: string): Promise<CapabilityVersion[]> {
    return this.request(`/v1/admin/capabilities/${encodeURIComponent(id)}/versions`);
  }

  decide(id: string, version: number, decision: 'APPROVE' | 'REJECT', reason: string): Promise<Capability> {
    return this.request(`/v1/admin/capabilities/${encodeURIComponent(id)}/decisions`, {
      method: 'POST',
      body: { version, decision, reason },
    });
  }

  rebuildIndex(): Promise<{ indexed: number }> {
    return this.request('/v1/admin/index/rebuild', { method: 'POST' });
  }

  // ------------------------------------------------------------------ plumbing

  private async request<T>(path: string, options: { method?: string; body?: unknown } = {}): Promise<T> {
    const hasBody = options.body !== undefined;
    const response = await this.fetchImpl(this.url(path), {
      method: options.method ?? 'GET',
      headers: await this.headers(hasBody ? { 'Content-Type': 'application/json' } : {}),
      ...(hasBody ? { body: JSON.stringify(options.body) } : {}),
    });
    if (!response.ok) {
      throw await toApiError(response);
    }
    return (await response.json()) as T;
  }

  private url(path: string): string {
    return `${this.baseUrl}${path}`;
  }

  private async headers(extra: Record<string, string>): Promise<Headers> {
    const headers = new Headers({ Accept: 'application/json', ...extra });
    const token = await this.getToken();
    if (token) {
      headers.set('Authorization', `Bearer ${token}`);
    }
    return headers;
  }
}
