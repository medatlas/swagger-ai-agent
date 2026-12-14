package com.swaggeraiagent.registry.api;

import com.swaggeraiagent.shared.domain.CapabilityId;
import java.time.Instant;

/** One immutable contract version, used for review diffs. */
public record CapabilityVersionView(CapabilityId id, int version, String contractHash, OperationContract contract,
                                    Instant createdAt) {
}
