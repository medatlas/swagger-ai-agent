package com.swaggeraiagent.registry.application;

import com.swaggeraiagent.registry.api.ApprovalDecision;
import com.swaggeraiagent.shared.domain.CapabilityId;
import java.time.Instant;

/** Append-only log of approval decisions, bound to exact capability versions. */
public interface ApprovalLog {

    void append(CapabilityId id, int version, ApprovalDecision decision, String actor, String reason, Instant at);
}
