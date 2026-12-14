package com.swaggeraiagent.execution.application;

import com.swaggeraiagent.execution.api.ToolSchemaProvider;
import com.swaggeraiagent.registry.api.ExecutableCapability;
import com.swaggeraiagent.registry.api.OperationContract;
import com.swaggeraiagent.registry.api.ParameterSpec;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Builds a closed JSON Schema ({@code additionalProperties: false}) for a tool's arguments: one property per
 * path/query/header parameter plus a body property when the operation accepts a JSON body.
 */
@Component
public class ToolInputSchemaFactory implements ToolSchemaProvider {

    static final String BODY_PROPERTY = "body";
    static final String BODY_PROPERTY_FALLBACK = "_body";

    private final JsonMapper json;

    public ToolInputSchemaFactory(JsonMapper json) {
        this.json = json;
    }

    @Override
    public String inputSchema(ExecutableCapability capability) {
        return json.writeValueAsString(build(capability.contract()));
    }

    ObjectNode build(OperationContract contract) {
        ObjectNode schema = json.createObjectNode();
        schema.put("type", "object");
        ObjectNode properties = schema.putObject("properties");
        ArrayNode required = json.createArrayNode();
        for (ParameterSpec parameter : contract.parameters()) {
            JsonNode parameterSchema = json.readTree(parameter.schemaJson());
            if (parameterSchema.isObject() && !parameterSchema.has("description")
                    && !parameter.description().isBlank()) {
                ((ObjectNode) parameterSchema).put("description", parameter.description());
            }
            properties.set(parameter.name(), parameterSchema);
            if (parameter.required()) {
                required.add(parameter.name());
            }
        }
        if (contract.requestBodySchemaJson() != null) {
            String bodyName = bodyPropertyName(contract);
            properties.set(bodyName, json.readTree(contract.requestBodySchemaJson()));
            if (contract.requestBodyRequired()) {
                required.add(bodyName);
            }
        }
        if (!required.isEmpty()) {
            schema.set("required", required);
        }
        schema.put("additionalProperties", false);
        return schema;
    }

    static String bodyPropertyName(OperationContract contract) {
        boolean clash = contract.parameters().stream().anyMatch(p -> p.name().equals(BODY_PROPERTY));
        return clash ? BODY_PROPERTY_FALLBACK : BODY_PROPERTY;
    }
}
