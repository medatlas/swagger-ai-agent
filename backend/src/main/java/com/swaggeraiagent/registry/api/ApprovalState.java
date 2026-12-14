package com.swaggeraiagent.registry.api;

/** Approval of the capability's current version. New and changed versions start as PENDING_APPROVAL. */
public enum ApprovalState {
    PENDING_APPROVAL,
    APPROVED,
    REJECTED
}
