import { useQuery } from '@tanstack/react-query';
import { useApi } from '../../app/api-context';
import { Badge } from '../../components/Badge';
import { formatDateTime } from '../../components/format';
import type { IngestionRun } from '../../api/types';
import { ingestionRunsKey } from './queryKeys';

function diffText(run: IngestionRun): string {
  const d = run.diff;
  if (!d) {
    return '';
  }
  const parts = [
    d.added.length && `${d.added.length} added`,
    d.contractChanged.length && `${d.contractChanged.length} contract changed`,
    d.metadataChanged.length && `${d.metadataChanged.length} metadata changed`,
    d.reactivated.length && `${d.reactivated.length} reactivated`,
    d.removed.length && `${d.removed.length} removed`,
    `${d.unchanged} unchanged`,
  ].filter(Boolean);
  return parts.join(', ');
}

const TONE = { SUCCEEDED: 'good', UNCHANGED: 'neutral', FAILED: 'bad' } as const;

export function IngestionRuns({ serviceId }: { serviceId: string }) {
  const api = useApi();
  const runs = useQuery({ queryKey: ingestionRunsKey(serviceId), queryFn: () => api.ingestionRuns(serviceId) });
  if (runs.isPending) {
    return <p className="muted small">Loading runs…</p>;
  }
  if (runs.isError || runs.data.length === 0) {
    return <p className="muted small">{runs.isError ? 'Could not load runs.' : 'Not ingested yet.'}</p>;
  }
  return (
    <ul className="runs">
      {runs.data.map((run) => (
        <li key={run.id}>
          <Badge tone={TONE[run.status]}>{run.status}</Badge>
          <span className="muted small">{formatDateTime(run.startedAt)} · {run.triggeredBy}</span>
          <span className="small">{run.error ?? diffText(run)}</span>
          {run.warnings.length > 0 && (
            <details className="small">
              <summary>{run.warnings.length} warning(s)</summary>
              <ul>
                {run.warnings.map((w) => (
                  <li key={w}>{w}</li>
                ))}
              </ul>
            </details>
          )}
        </li>
      ))}
    </ul>
  );
}
