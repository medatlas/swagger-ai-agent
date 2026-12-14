package com.swaggeraiagent.registry.api;

import java.util.List;
import java.util.Objects;

/**
 * Exact, normalized execution contract of one operation. Descriptions are excluded on purpose: a description-only
 * change must not create a new contract version.
 *
 * @param requestBodySchemaJson canonical JSON Schema of the JSON request body, or {@code null}
 * @param responseSchemaJson    canonical JSON Schema of the successful JSON response, or {@code null}
 */
public record OperationContract(
        String method,
        String pathTemplate,
        List<ParameterSpec> parameters,
        String requestBodySchemaJson,
        boolean requestBodyRequired,
        String responseSchemaJson,
        List<String> securitySchemes) {

    public OperationContract {
        Objects.requireNonNull(method, "method");
        Objects.requireNonNull(pathTemplate, "pathTemplate");
        parameters = List.copyOf(parameters);
        securitySchemes = List.copyOf(securitySchemes);
    }
}
