package com.swaggeraiagent.ingestion.application;

import com.swaggeraiagent.registry.api.NormalizedOperation;
import java.util.List;

/** Normalizer output: supported operations plus warnings for anything skipped. */
public record ParsedSpec(String title, List<NormalizedOperation> operations, List<String> warnings) {

    public ParsedSpec {
        operations = List.copyOf(operations);
        warnings = List.copyOf(warnings);
    }
}
