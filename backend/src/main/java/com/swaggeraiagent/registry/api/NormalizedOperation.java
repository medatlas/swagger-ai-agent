package com.swaggeraiagent.registry.api;

import com.swaggeraiagent.shared.domain.RiskLevel;
import java.util.List;
import java.util.Objects;

/**
 * Ingestion output for one operation.
 *
 * @param suggestedRisk initial risk classification; vendor-extension hints can only raise it
 * @param contractHash  SHA-256 of the canonical {@link OperationContract}
 * @param semanticHash  SHA-256 of summary, description, tags and deprecation flag
 */
public record NormalizedOperation(
        String operationId,
        String summary,
        String description,
        List<String> tags,
        boolean deprecated,
        RiskLevel suggestedRisk,
        OperationContract contract,
        String contractHash,
        String semanticHash) {

    public NormalizedOperation {
        Objects.requireNonNull(operationId, "operationId");
        Objects.requireNonNull(suggestedRisk, "suggestedRisk");
        Objects.requireNonNull(contract, "contract");
        Objects.requireNonNull(contractHash, "contractHash");
        Objects.requireNonNull(semanticHash, "semanticHash");
        summary = summary == null ? "" : summary;
        description = description == null ? "" : description;
        tags = List.copyOf(tags);
    }
}
