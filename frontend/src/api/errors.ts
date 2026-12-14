import type { Problem } from './types';

/** A failed API call. `code` is the backend's stable ErrorCode; show `correlationId` to users for support. */
export class ApiError extends Error {
  readonly status: number;
  readonly code: string;
  readonly correlationId: string | undefined;

  constructor(status: number, problem: Problem) {
    super(problem.detail ?? problem.title ?? `Request failed with status ${status}`);
    this.name = 'ApiError';
    this.status = status;
    this.code = problem.code ?? 'UNKNOWN';
    this.correlationId = problem.correlationId;
  }
}

export async function toApiError(response: Response): Promise<ApiError> {
  let problem: Problem = {};
  try {
    const body: unknown = await response.json();
    if (body && typeof body === 'object') {
      problem = body;
    }
  } catch {
    // Non-JSON error body (proxy error page etc.): fall back to the status line.
  }
  return new ApiError(response.status, problem);
}

/** User-facing text for an error; never shows stack traces or raw upstream output. */
export function describeError(error: unknown): string {
  if (error instanceof ApiError) {
    const ref = error.correlationId ? ` (reference ${error.correlationId})` : '';
    switch (error.code) {
      case 'MODEL_UNAVAILABLE':
        return `The AI model is not configured or not reachable.${ref}`;
      case 'QUOTA_EXCEEDED':
        return `You are sending requests too quickly. Please wait a moment.${ref}`;
      case 'FORBIDDEN':
        return `You do not have access to this.${ref}`;
      default:
        return `${error.message}${ref}`;
    }
  }
  return error instanceof Error ? error.message : 'Something went wrong.';
}
