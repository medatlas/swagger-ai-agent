import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { useApi } from '../../app/api-context';
import type { Capability } from '../../api/types';
import { ApprovalBadge, LifecycleBadge, RiskBadge } from '../../components/Badge';
import { ErrorBanner } from '../../components/ErrorBanner';
import { formatDateTime } from '../../components/format';
import { capabilitiesKey, capabilityVersionsKey } from './queryKeys';

/** Review panel: shows the exact contract version being approved, so approval is pinned to what was reviewed. */
export function CapabilityDetail({ capability, onClose }: { capability: Capability; onClose: () => void }) {
  const api = useApi();
  const queryClient = useQueryClient();
  const [reason, setReason] = useState('');
  const versions = useQuery({
    queryKey: capabilityVersionsKey(capability.id),
    queryFn: () => api.capabilityVersions(capability.id),
  });
  const current = versions.data?.find((v) => v.version === capability.currentVersion);

  const decide = useMutation({
    mutationFn: (decision: 'APPROVE' | 'REJECT') =>
      api.decide(capability.id, capability.currentVersion, decision, reason.trim()),
    onSuccess: () => {
      setReason('');
      void queryClient.invalidateQueries({ queryKey: capabilitiesKey });
    },
  });

  const writes = capability.riskLevel !== 'READ_ONLY';
  const removed = capability.lifecycle === 'REMOVED';

  return (
    <aside className="detail card" aria-label={`Capability ${capability.id}`}>
      <header className="card-header">
        <div>
          <h2>{capability.summary || capability.operationId}</h2>
          <code className="small">{capability.id}</code>
        </div>
        <button type="button" className="btn ghost small" onClick={onClose} aria-label="Close details">
          ✕
        </button>
      </header>
      <div className="badges">
        <RiskBadge risk={capability.riskLevel} />
        <ApprovalBadge state={capability.approvalState} />
        <LifecycleBadge lifecycle={capability.lifecycle} />
      </div>
      {capability.description && <p>{capability.description}</p>}
      <dl className="facts">
        <dt>Endpoint</dt>
        <dd><code>{capability.method} {capability.path}</code></dd>
        <dt>Domain</dt>
        <dd>{capability.domain}</dd>
        <dt>Version</dt>
        <dd>
          v{capability.currentVersion}
          {capability.approvedVersion !== null && capability.approvedVersion !== capability.currentVersion &&
            ` (approved: v${capability.approvedVersion})`}
        </dd>
        <dt>Updated</dt>
        <dd>{formatDateTime(capability.updatedAt)}</dd>
      </dl>

      <h3>Parameters</h3>
      {versions.isError && <ErrorBanner error={versions.error} />}
      {current?.contract.parameters.length === 0 && <p className="muted small">None</p>}
      {current && current.contract.parameters.length > 0 && (
        <table className="table compact">
          <thead>
            <tr><th>Name</th><th>In</th><th>Required</th><th>Description</th></tr>
          </thead>
          <tbody>
            {current.contract.parameters.map((p) => (
              <tr key={`${p.in}:${p.name}`}>
                <td><code>{p.name}</code></td>
                <td>{p.in.toLowerCase()}</td>
                <td>{p.required ? 'yes' : 'no'}</td>
                <td>{p.description}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      {current?.contract.requestBodySchema != null && (
        <details>
          <summary>Request body schema</summary>
          <pre className="schema">{JSON.stringify(current.contract.requestBodySchema, null, 2)}</pre>
        </details>
      )}
      {current?.contract.responseSchema != null && (
        <details>
          <summary>Response schema</summary>
          <pre className="schema">{JSON.stringify(current.contract.responseSchema, null, 2)}</pre>
        </details>
      )}

      {!removed && (
        <div className="decision">
          <h3>Decision for v{capability.currentVersion}</h3>
          {writes && (
            <p className="banner warn">
              This operation changes data. Approving makes it visible in the registry, but the execution policy
              still blocks writes until write workflows with confirmation are enabled.
            </p>
          )}
          <label>
            Reason (recorded in the audit log)
            <textarea rows={2} maxLength={500} value={reason} onChange={(e) => setReason(e.target.value)} />
          </label>
          {decide.isError && <ErrorBanner error={decide.error} />}
          <div className="actions">
            <button type="button" className="btn danger" disabled={decide.isPending}
                    onClick={() => decide.mutate('REJECT')}>
              Reject
            </button>
            <button type="button" className="btn primary" disabled={decide.isPending}
                    onClick={() => decide.mutate('APPROVE')}>
              Approve v{capability.currentVersion}
            </button>
          </div>
        </div>
      )}
    </aside>
  );
}
