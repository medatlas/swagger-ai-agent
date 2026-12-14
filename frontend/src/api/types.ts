/** Wire types of the backend REST API (/api/v1). Kept in step with the backend's web DTOs. */

export type OutcomeStatus = 'ANSWERED' | 'NEEDS_CLARIFICATION' | 'NO_CAPABILITY' | 'BUDGET_EXHAUSTED';

export interface Evidence {
  capabilityId: string;
  version: number;
  serviceId: string;
  operationId: string;
  summary: string;
  success: boolean;
  httpStatus: number;
  errorCode: string | null;
  durationMs: number;
}

export interface ChatOutcome {
  conversationId: string;
  status: OutcomeStatus;
  message: string;
  evidence: Evidence[];
  toolCalls: number;
  tokensUsed: number;
}

export type ProgressStage =
  | 'RETRIEVING'
  | 'TOOLS_SELECTED'
  | 'THINKING'
  | 'CALLING_TOOL'
  | 'TOOL_COMPLETED'
  | 'COMPOSING';

export interface ProgressEvent {
  stage: ProgressStage;
  message: string;
}

export interface ConversationSummary {
  id: string;
  title: string;
  updatedAt: string;
}

export interface ConversationMessage {
  role: 'user' | 'assistant';
  content: string;
  status: OutcomeStatus | null;
  evidence: Evidence[];
  createdAt: string;
}

export interface ConversationView {
  id: string;
  title: string;
  messages: ConversationMessage[];
}

export interface Me {
  username: string;
  tenant: string;
  roles: string[];
}

export type CredentialMode = 'NONE' | 'RELAY_USER_TOKEN';

export interface ServiceRequest {
  id: string;
  displayName: string;
  baseUrl: string;
  specPath: string;
  domain: string;
  credentialMode: CredentialMode;
  enabled: boolean;
}

export interface ServiceResponse extends ServiceRequest {
  updatedAt: string;
}

export interface DiffResponse {
  added: string[];
  contractChanged: string[];
  metadataChanged: string[];
  reactivated: string[];
  removed: string[];
  unchanged: number;
}

export interface IngestionRun {
  id: string;
  serviceId: string;
  triggeredBy: string;
  status: 'SUCCEEDED' | 'UNCHANGED' | 'FAILED';
  startedAt: string;
  finishedAt: string | null;
  diff: DiffResponse | null;
  warnings: string[];
  error: string | null;
}

export type Lifecycle = 'ACTIVE' | 'DEPRECATED' | 'REMOVED';
export type ApprovalState = 'PENDING_APPROVAL' | 'APPROVED' | 'REJECTED';
export type RiskLevel = 'READ_ONLY' | 'LOW_RISK_WRITE' | 'BUSINESS_CRITICAL_WRITE' | 'RESTRICTED';

export interface Capability {
  id: string;
  serviceId: string;
  operationId: string;
  domain: string;
  lifecycle: Lifecycle;
  approvalState: ApprovalState;
  currentVersion: number;
  approvedVersion: number | null;
  riskLevel: RiskLevel;
  summary: string;
  description: string;
  tags: string[];
  method: string;
  path: string;
  updatedAt: string;
}

export interface ParameterContract {
  name: string;
  in: 'PATH' | 'QUERY' | 'HEADER';
  required: boolean;
  description: string;
  schema: unknown;
}

export interface CapabilityVersion {
  version: number;
  contractHash: string;
  createdAt: string;
  contract: {
    method: string;
    path: string;
    parameters: ParameterContract[];
    requestBodySchema: unknown;
    requestBodyRequired: boolean;
    responseSchema: unknown;
    securitySchemes: string[];
  };
}

export interface CapabilityFilter {
  serviceId?: string | undefined;
  approvalState?: ApprovalState | undefined;
  lifecycle?: Lifecycle | undefined;
}

/** RFC 9457 problem detail as produced by the backend, with its stable error code and correlation id. */
export interface Problem {
  title?: string;
  status?: number;
  detail?: string;
  code?: string;
  correlationId?: string;
}
