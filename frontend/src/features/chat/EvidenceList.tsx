import type { Evidence } from '../../api/types';
import { formatDuration } from '../../components/format';

/** Shows which governed API calls produced an answer, so users can judge and verify it. */
export function EvidenceList({ evidence }: { evidence: Evidence[] }) {
  if (evidence.length === 0) {
    return null;
  }
  const failed = evidence.filter((e) => !e.success).length;
  return (
    <details className="evidence">
      <summary>
        Based on {evidence.length} API call{evidence.length === 1 ? '' : 's'}
        {failed > 0 && ` (${failed} failed)`}
      </summary>
      <ul>
        {evidence.map((e, index) => (
          <li key={`${e.capabilityId}-${index}`} className={e.success ? 'ok' : 'failed'}>
            <span className="evidence-status" aria-label={e.success ? 'succeeded' : 'failed'}>
              {e.success ? '✓' : '✕'}
            </span>
            <span className="evidence-main">
              <strong>{e.summary || e.operationId}</strong>
              <code>
                {e.serviceId} · {e.operationId} v{e.version}
              </code>
            </span>
            <span className="evidence-meta">
              {e.httpStatus > 0 && <>HTTP {e.httpStatus} · </>}
              {e.errorCode && <>{e.errorCode} · </>}
              {formatDuration(e.durationMs)}
            </span>
          </li>
        ))}
      </ul>
    </details>
  );
}
