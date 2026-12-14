import { useMutation, useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { useApi } from '../../app/api-context';
import type { ApprovalState, CapabilityFilter, Lifecycle } from '../../api/types';
import { ApprovalBadge, LifecycleBadge, RiskBadge } from '../../components/Badge';
import { ErrorBanner } from '../../components/ErrorBanner';
import { Spinner } from '../../components/Spinner';
import { CapabilityDetail } from './CapabilityDetail';
import { capabilitiesKey } from './queryKeys';

export function CapabilitiesPage() {
  const api = useApi();
  const [filter, setFilter] = useState<CapabilityFilter>({ approvalState: 'PENDING_APPROVAL', lifecycle: 'ACTIVE' });
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const capabilities = useQuery({
    queryKey: [...capabilitiesKey, filter],
    queryFn: () => api.capabilities(filter),
  });
  const rebuild = useMutation({ mutationFn: () => api.rebuildIndex() });
  const selected = capabilities.data?.find((c) => c.id === selectedId);

  const update = (change: CapabilityFilter) => {
    setFilter((f) => ({ ...f, ...change }));
  };

  return (
    <section className="page">
      <header className="page-header">
        <div>
          <h1>Capabilities</h1>
          <p className="muted">
            Operations discovered from registered services. Only active, approved versions are searchable and
            callable by the agent.
          </p>
        </div>
        <button type="button" className="btn ghost" disabled={rebuild.isPending} onClick={() => rebuild.mutate()}>
          {rebuild.isPending ? 'Rebuilding…' : 'Rebuild search index'}
        </button>
      </header>
      {rebuild.isSuccess && <p className="banner info">Indexed {rebuild.data.indexed} capabilities.</p>}
      {rebuild.isError && <ErrorBanner error={rebuild.error} />}

      <div className="filters" role="search">
        <label>
          Approval
          <select value={filter.approvalState ?? ''} onChange={(e) => update({ approvalState: (e.target.value || undefined) as ApprovalState | undefined })}>
            <option value="">All</option>
            {(['PENDING_APPROVAL', 'APPROVED', 'REJECTED'] satisfies ApprovalState[]).map((s) => (
              <option key={s} value={s}>{s.replace('_', ' ').toLowerCase()}</option>
            ))}
          </select>
        </label>
        <label>
          Lifecycle
          <select value={filter.lifecycle ?? ''} onChange={(e) => update({ lifecycle: (e.target.value || undefined) as Lifecycle | undefined })}>
            <option value="">All</option>
            {(['ACTIVE', 'DEPRECATED', 'REMOVED'] satisfies Lifecycle[]).map((s) => (
              <option key={s} value={s}>{s.toLowerCase()}</option>
            ))}
          </select>
        </label>
        <label>
          Service
          <input value={filter.serviceId ?? ''} placeholder="any" onChange={(e) => update({ serviceId: e.target.value.trim() || undefined })} />
        </label>
      </div>

      <div className={selected ? 'split' : undefined}>
        <div>
          {capabilities.isPending && <Spinner label="Loading capabilities…" />}
          {capabilities.isError && <ErrorBanner error={capabilities.error} onRetry={() => void capabilities.refetch()} />}
          {capabilities.data?.length === 0 && <p className="muted">No capabilities match these filters.</p>}
          {capabilities.data && capabilities.data.length > 0 && (
            <table className="table">
              <thead>
                <tr><th>Operation</th><th>Endpoint</th><th>Risk</th><th>Status</th><th>Version</th></tr>
              </thead>
              <tbody>
                {capabilities.data.map((c) => (
                  <tr key={c.id} className={c.id === selectedId ? 'selected' : undefined}>
                    <td>
                      <button type="button" className="link" onClick={() => setSelectedId(c.id)}>
                        {c.summary || c.operationId}
                      </button>
                      <div className="muted small">{c.serviceId}</div>
                    </td>
                    <td><code className="small">{c.method} {c.path}</code></td>
                    <td><RiskBadge risk={c.riskLevel} /></td>
                    <td>
                      <ApprovalBadge state={c.approvalState} />{' '}
                      {c.lifecycle !== 'ACTIVE' && <LifecycleBadge lifecycle={c.lifecycle} />}
                    </td>
                    <td>v{c.currentVersion}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>
        {selected && <CapabilityDetail key={selected.id} capability={selected} onClose={() => setSelectedId(null)} />}
      </div>
    </section>
  );
}
