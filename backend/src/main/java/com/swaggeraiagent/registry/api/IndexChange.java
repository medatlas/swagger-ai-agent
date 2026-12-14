package com.swaggeraiagent.registry.api;

import com.swaggeraiagent.shared.domain.CapabilityId;

/** Outbox entry telling the indexer that a capability's searchable state changed. */
public record IndexChange(long id, CapabilityId capabilityId, int attempts) {
}
