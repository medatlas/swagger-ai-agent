import { useState, type SubmitEvent } from 'react';
import type { CredentialMode, ServiceRequest } from '../../api/types';

const SLUG = '^[a-z0-9][a-z0-9-]{1,62}$';

const EMPTY: ServiceRequest = {
  id: '',
  displayName: '',
  baseUrl: 'https://',
  specPath: '/v3/api-docs',
  domain: '',
  credentialMode: 'RELAY_USER_TOKEN',
  enabled: true,
};

interface ServiceFormProps {
  initial?: ServiceRequest;
  submitting: boolean;
  onSubmit: (service: ServiceRequest) => void;
  onCancel: () => void;
}

/** Register or edit a service. Field rules mirror the backend's validation; the backend stays authoritative. */
export function ServiceForm({ initial, submitting, onSubmit, onCancel }: ServiceFormProps) {
  const [service, setService] = useState<ServiceRequest>(initial ?? EMPTY);
  const editing = initial !== undefined;
  const set = <K extends keyof ServiceRequest>(key: K, value: ServiceRequest[K]) => {
    setService((s) => ({ ...s, [key]: value }));
  };
  const submit = (event: SubmitEvent<HTMLFormElement>) => {
    event.preventDefault();
    onSubmit({ ...service, baseUrl: service.baseUrl.trim(), specPath: service.specPath.trim() });
  };

  return (
    <form className="card form" onSubmit={submit} aria-label={editing ? 'Edit service' : 'Register service'}>
      <h2>{editing ? `Edit ${initial.displayName}` : 'Register a service'}</h2>
      <div className="form-grid">
        <label>
          Service ID
          <input required pattern={SLUG} disabled={editing} value={service.id}
                 onChange={(e) => set('id', e.target.value)} placeholder="order-service" />
        </label>
        <label>
          Display name
          <input required maxLength={120} value={service.displayName}
                 onChange={(e) => set('displayName', e.target.value)} placeholder="Order Service" />
        </label>
        <label>
          Base URL
          <input required type="url" maxLength={500} value={service.baseUrl}
                 onChange={(e) => set('baseUrl', e.target.value)} placeholder="https://orders.internal/" />
          <small className="muted">The agent may only call URLs under this base.</small>
        </label>
        <label>
          OpenAPI path
          <input required maxLength={200} value={service.specPath}
                 onChange={(e) => set('specPath', e.target.value)} />
        </label>
        <label>
          Business domain
          <input required pattern={SLUG} value={service.domain}
                 onChange={(e) => set('domain', e.target.value)} placeholder="order-management" />
        </label>
        <label>
          Credentials
          <select value={service.credentialMode}
                  onChange={(e) => set('credentialMode', e.target.value as CredentialMode)}>
            <option value="RELAY_USER_TOKEN">Relay the signed-in user&apos;s token</option>
            <option value="NONE">None (public API)</option>
          </select>
        </label>
        <label className="checkbox">
          <input type="checkbox" checked={service.enabled} onChange={(e) => set('enabled', e.target.checked)} />
          Enabled
        </label>
      </div>
      <div className="actions">
        <button type="button" className="btn ghost" onClick={onCancel}>
          Cancel
        </button>
        <button type="submit" className="btn primary" disabled={submitting}>
          {editing ? 'Save' : 'Register'}
        </button>
      </div>
    </form>
  );
}
