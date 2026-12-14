package com.swaggeraiagent.indexing.api;

import com.swaggeraiagent.shared.domain.CapabilityId;

/** A search hit: a capability reference and its similarity score. Never contains execution details. */
public record IndexHit(CapabilityId id, int version, double score) {
}
