package com.swaggeraiagent.registry.infrastructure;

import com.swaggeraiagent.registry.api.OperationContract;
import com.swaggeraiagent.registry.api.ParameterLocation;
import com.swaggeraiagent.registry.api.ParameterSpec;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** Stores contracts as readable JSONB with schemas embedded as objects rather than escaped strings. */
@Component
class ContractJsonCodec {

    private final JsonMapper json;

    ContractJsonCodec(JsonMapper json) {
        this.json = json;
    }

    String write(OperationContract contract) {
        ObjectNode root = json.createObjectNode();
        root.put("method", contract.method());
        root.put("pathTemplate", contract.pathTemplate());
        ArrayNode params = root.putArray("parameters");
        for (ParameterSpec p : contract.parameters()) {
            ObjectNode node = params.addObject();
            node.put("name", p.name());
            node.put("in", p.location().name());
            node.put("required", p.required());
            node.put("description", p.description());
            node.set("schema", json.readTree(p.schemaJson()));
        }
        if (contract.requestBodySchemaJson() != null) {
            root.set("requestBodySchema", json.readTree(contract.requestBodySchemaJson()));
        }
        root.put("requestBodyRequired", contract.requestBodyRequired());
        if (contract.responseSchemaJson() != null) {
            root.set("responseSchema", json.readTree(contract.responseSchemaJson()));
        }
        ArrayNode security = root.putArray("securitySchemes");
        contract.securitySchemes().forEach(security::add);
        return json.writeValueAsString(root);
    }

    OperationContract read(String raw) {
        JsonNode root = json.readTree(raw);
        List<ParameterSpec> parameters = new ArrayList<>();
        for (JsonNode p : root.path("parameters")) {
            parameters.add(new ParameterSpec(p.path("name").asString(),
                    ParameterLocation.valueOf(p.path("in").asString()), p.path("required").asBoolean(),
                    p.path("description").asString(""), json.writeValueAsString(p.path("schema"))));
        }
        List<String> security = new ArrayList<>();
        root.path("securitySchemes").forEach(s -> security.add(s.asString()));
        return new OperationContract(root.path("method").asString(), root.path("pathTemplate").asString(),
                parameters, optionalJson(root.get("requestBodySchema")), root.path("requestBodyRequired").asBoolean(),
                optionalJson(root.get("responseSchema")), security);
    }

    private String optionalJson(JsonNode node) {
        return node == null || node.isNull() || node.isMissingNode() ? null : json.writeValueAsString(node);
    }
}
