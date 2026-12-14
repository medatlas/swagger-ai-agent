package com.swaggeraiagent.shared.domain;

import java.util.Objects;

/** Reference to one immutable version of a capability contract. */
public record CapabilityRef(CapabilityId id, int version) {

    public CapabilityRef {
        Objects.requireNonNull(id, "id");
        if (version < 1) {
            throw new IllegalArgumentException("version must be >= 1");
        }
    }

    @Override
    public String toString() {
        return id + "@v" + version;
    }
}
