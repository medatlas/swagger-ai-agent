import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { useApi } from '../../app/api-context';
import type { ServiceRequest, ServiceResponse } from '../../api/types';
import { Badge } from '../../components/Badge';
import { ErrorBanner } from '../../components/ErrorBanner';
import { Spinner } from '../../components/Spinner';
import { formatDateTime } from '../../components/format';
import { IngestionRuns } from './IngestionRuns';
import { capabilitiesKey, ingestionRunsKey, servicesKey } from './queryKeys';
import { ServiceForm } from './ServiceForm';

type Editing = { mode: 'new' } | { mode: 'edit'; service: ServiceResponse } | null;

export function ServicesPage() {
  const api = useApi();
  const queryClient = useQueryClient();
  const services = useQuery({ queryKey: servicesKey, queryFn: () => api.services() });
  const [editing, setEditing] = useState<Editing>(null);

  const save = useMutation({
    mutationFn: (service: ServiceRequest) =>
      editing?.mode === 'edit' ? api.updateService(service) : api.registerService(service),
    onSuccess: () => {
      setEditing(null);
      void queryClient.invalidateQueries({ queryKey: servicesKey });
    },
  });

  const ingest = useMutation({
    mutationFn: (serviceId: string) => api.ingest(serviceId),
    onSettled: (_run, _error, serviceId) => {
      void queryClient.invalidateQueries({ queryKey: ingestionRunsKey(serviceId) });
      void queryClient.invalidateQueries({ queryKey: capabilitiesKey });
    },
  });

  return (
    <section className="page">
      <header className="page-header">
        <div>
          <h1>Services</h1>
          <p className="muted">
            Registered OpenAPI sources. Ingestion discovers operations; new operations wait for approval under
            Capabilities.
          </p>
        </div>
        {!editing && (
          <button type="button" className="btn primary" onClick={() => setEditing({ mode: 'new' })}>
            Register service
          </button>
        )}
      </header>

      {editing && (
        <ServiceForm
          {...(editing.mode === 'edit' ? { initial: toRequest(editing.service) } : {})}
          submitting={save.isPending}
          onSubmit={(s) => save.mutate(s)}
          onCancel={() => {
            setEditing(null);
            save.reset();
          }}
        />
      )}
      {save.isError && <ErrorBanner error={save.error} />}
      {ingest.isError && <ErrorBanner error={ingest.error} />}

      {services.isPending && <Spinner label="Loading services…" />}
      {services.isError && <ErrorBanner error={services.error} onRetry={() => void services.refetch()} />}
      {services.data?.length === 0 && <p className="muted">No services registered yet.</p>}

      <div className="cards">
        {services.data?.map((s) => (
          <article key={s.id} className="card">
            <header className="card-header">
              <div>
                <h2>{s.displayName}</h2>
                <code className="small">{s.id}</code>
              </div>
              <Badge tone={s.enabled ? 'good' : 'neutral'}>{s.enabled ? 'Enabled' : 'Disabled'}</Badge>
            </header>
            <dl className="facts">
              <dt>Domain</dt>
              <dd>{s.domain}</dd>
              <dt>Base URL</dt>
              <dd><code>{s.baseUrl}</code></dd>
              <dt>OpenAPI</dt>
              <dd><code>{s.specPath}</code></dd>
              <dt>Credentials</dt>
              <dd>{s.credentialMode === 'RELAY_USER_TOKEN' ? "User's token" : 'None'}</dd>
              <dt>Updated</dt>
              <dd>{formatDateTime(s.updatedAt)}</dd>
            </dl>
            <h3>Recent ingestions</h3>
            <IngestionRuns serviceId={s.id} />
            <div className="actions">
              <button type="button" className="btn ghost" onClick={() => setEditing({ mode: 'edit', service: s })}>
                Edit
              </button>
              <button
                type="button"
                className="btn"
                disabled={!s.enabled || (ingest.isPending && ingest.variables === s.id)}
                onClick={() => ingest.mutate(s.id)}
              >
                {ingest.isPending && ingest.variables === s.id ? 'Ingesting…' : 'Ingest now'}
              </button>
            </div>
          </article>
        ))}
      </div>
    </section>
  );
}

function toRequest(s: ServiceResponse): ServiceRequest {
  return {
    id: s.id,
    displayName: s.displayName,
    baseUrl: s.baseUrl,
    specPath: s.specPath,
    domain: s.domain,
    credentialMode: s.credentialMode,
    enabled: s.enabled,
  };
}
