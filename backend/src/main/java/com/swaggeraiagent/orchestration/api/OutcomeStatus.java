package com.swaggeraiagent.orchestration.api;

/** Terminal state of one chat turn. */
public enum OutcomeStatus {
    ANSWERED,
    NEEDS_CLARIFICATION,
    NO_CAPABILITY,
    BUDGET_EXHAUSTED
}
