package com.swaggeraiagent.registry.api;

import com.swaggeraiagent.shared.domain.CapabilityId;
import java.util.List;

/** Reviewable diff produced by one ingestion run. */
public record ReconciliationResult(
        List<CapabilityId> added,
        List<CapabilityId> contractChanged,
        List<CapabilityId> metadataChanged,
        List<CapabilityId> reactivated,
        List<CapabilityId> removed,
        int unchanged) {

    public ReconciliationResult {
        added = List.copyOf(added);
        contractChanged = List.copyOf(contractChanged);
        metadataChanged = List.copyOf(metadataChanged);
        reactivated = List.copyOf(reactivated);
        removed = List.copyOf(removed);
    }

    public boolean hasChanges() {
        return !(added.isEmpty() && contractChanged.isEmpty() && metadataChanged.isEmpty() && reactivated.isEmpty()
                && removed.isEmpty());
    }
}
