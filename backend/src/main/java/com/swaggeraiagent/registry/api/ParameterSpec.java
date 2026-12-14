package com.swaggeraiagent.registry.api;

import java.util.Objects;

/**
 * One operation parameter.
 *
 * @param schemaJson canonical JSON Schema of the parameter value (local references already resolved)
 */
public record ParameterSpec(String name, ParameterLocation location, boolean required, String description,
                            String schemaJson) {

    public ParameterSpec {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(location, "location");
        Objects.requireNonNull(schemaJson, "schemaJson");
        description = description == null ? "" : description;
    }
}
