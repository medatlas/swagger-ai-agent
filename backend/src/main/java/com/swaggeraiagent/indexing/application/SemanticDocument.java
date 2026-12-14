package com.swaggeraiagent.indexing.application;

import com.swaggeraiagent.shared.domain.CapabilityId;
import java.util.Objects;

/** Searchable text plus filter metadata for one capability version. */
public record SemanticDocument(CapabilityId id, int version, String domain, String serviceId, String text) {

    public SemanticDocument {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(domain, "domain");
        Objects.requireNonNull(text, "text");
    }
}
