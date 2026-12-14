import { describeError } from '../api/errors';

export function ErrorBanner({ error, onRetry }: { error: unknown; onRetry?: () => void }) {
  return (
    <div className="banner error" role="alert">
      <span>{describeError(error)}</span>
      {onRetry && (
        <button type="button" className="btn ghost small" onClick={onRetry}>
          Retry
        </button>
      )}
    </div>
  );
}
