import type { ApprovalState, Lifecycle, OutcomeStatus, RiskLevel } from '../api/types';

type Tone = 'neutral' | 'good' | 'warn' | 'bad' | 'info';

export function Badge({ tone = 'neutral', children }: { tone?: Tone; children: string }) {
  return <span className={`badge ${tone}`}>{children}</span>;
}

const RISK: Record<RiskLevel, { tone: Tone; label: string }> = {
  READ_ONLY: { tone: 'good', label: 'Read-only' },
  LOW_RISK_WRITE: { tone: 'warn', label: 'Low-risk write' },
  BUSINESS_CRITICAL_WRITE: { tone: 'bad', label: 'Critical write' },
  RESTRICTED: { tone: 'bad', label: 'Restricted' },
};

const APPROVAL: Record<ApprovalState, { tone: Tone; label: string }> = {
  PENDING_APPROVAL: { tone: 'warn', label: 'Pending approval' },
  APPROVED: { tone: 'good', label: 'Approved' },
  REJECTED: { tone: 'bad', label: 'Rejected' },
};

const LIFECYCLE: Record<Lifecycle, { tone: Tone; label: string }> = {
  ACTIVE: { tone: 'info', label: 'Active' },
  DEPRECATED: { tone: 'warn', label: 'Deprecated' },
  REMOVED: { tone: 'neutral', label: 'Removed' },
};

const OUTCOME: Record<OutcomeStatus, { tone: Tone; label: string } | null> = {
  ANSWERED: null,
  NEEDS_CLARIFICATION: { tone: 'info', label: 'Needs clarification' },
  NO_CAPABILITY: { tone: 'warn', label: 'No matching capability' },
  BUDGET_EXHAUSTED: { tone: 'warn', label: 'Stopped: budget reached' },
};

export const RiskBadge = ({ risk }: { risk: RiskLevel }) => <Badge tone={RISK[risk].tone}>{RISK[risk].label}</Badge>;

export const ApprovalBadge = ({ state }: { state: ApprovalState }) => (
  <Badge tone={APPROVAL[state].tone}>{APPROVAL[state].label}</Badge>
);

export const LifecycleBadge = ({ lifecycle }: { lifecycle: Lifecycle }) => (
  <Badge tone={LIFECYCLE[lifecycle].tone}>{LIFECYCLE[lifecycle].label}</Badge>
);

export function OutcomeBadge({ status }: { status: OutcomeStatus | null }) {
  const outcome = status ? OUTCOME[status] : null;
  return outcome ? <Badge tone={outcome.tone}>{outcome.label}</Badge> : null;
}
