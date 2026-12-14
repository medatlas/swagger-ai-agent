package com.swaggeraiagent.shared.error;

/** Stable, client-visible error codes. Mapped to HTTP status once, at the API edge. */
public enum ErrorCode {
    NOT_FOUND,
    VALIDATION_FAILED,
    CONFLICT,
    FORBIDDEN,
    POLICY_DENIED,
    STALE_CAPABILITY,
    DESTINATION_NOT_ALLOWED,
    QUOTA_EXCEEDED,
    BUDGET_EXHAUSTED,
    SPEC_INVALID,
    SPEC_UNREACHABLE,
    UPSTREAM_FAILURE,
    UPSTREAM_TIMEOUT,
    MALFORMED_RESPONSE,
    SERVICE_UNAVAILABLE,
    MODEL_UNAVAILABLE,
    INTERNAL_ERROR
}
