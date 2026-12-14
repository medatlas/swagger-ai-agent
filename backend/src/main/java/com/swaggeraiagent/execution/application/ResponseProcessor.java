package com.swaggeraiagent.execution.application;

import com.swaggeraiagent.registry.api.ExecutableCapability;
import com.swaggeraiagent.shared.error.ErrorCode;
import com.swaggeraiagent.shared.error.PlatformException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Turns a successful downstream response into model-safe output: parse, validate against the registered response
 * schema (fail closed), redact sensitive fields and bound the size.
 */
@Component
class ResponseProcessor {

    static final String REDACTED = "[REDACTED]";

    private final ArgumentValidator validator;
    private final ExecutionProperties properties;
    private final JsonMapper json;
    private final Set<String> sensitive;

    ResponseProcessor(ArgumentValidator validator, ExecutionProperties properties, JsonMapper json) {
        this.validator = validator;
        this.properties = properties;
        this.json = json;
        this.sensitive = properties.sensitiveFields().stream()
                .map(ResponseProcessor::normalizeKey)
                .collect(Collectors.toUnmodifiableSet());
    }

    String process(ExecutableCapability capability, HttpResult result) {
        if (result.body() == null || result.body().length == 0) {
            return "{\"status\":" + result.status() + ",\"data\":null}";
        }
        JsonNode body;
        try {
            body = json.readTree(new String(result.body(), StandardCharsets.UTF_8));
        } catch (JacksonException e) {
            throw new PlatformException(ErrorCode.MALFORMED_RESPONSE, "Service returned a non-JSON response");
        }
        List<String> violations = validator.validateResponse(capability, body);
        if (!violations.isEmpty()) {
            throw new PlatformException(ErrorCode.MALFORMED_RESPONSE,
                    "Response does not match the registered schema: " + String.join("; ", violations));
        }
        return bound(redact(body));
    }

    JsonNode redact(JsonNode node) {
        if (node.isObject()) {
            ObjectNode copy = json.createObjectNode();
            for (Map.Entry<String, JsonNode> field : node.properties()) {
                copy.set(field.getKey(), sensitive.contains(normalizeKey(field.getKey()))
                        ? copy.stringNode(REDACTED) : redact(field.getValue()));
            }
            return copy;
        }
        if (node.isArray()) {
            ArrayNode copy = json.createArrayNode();
            node.forEach(item -> copy.add(redact(item)));
            return copy;
        }
        return node;
    }

    /** Keeps output within the model budget; arrays are trimmed item by item and marked as truncated. */
    private String bound(JsonNode node) {
        String serialized = json.writeValueAsString(node);
        int max = properties.maxOutputChars();
        if (serialized.length() <= max) {
            return serialized;
        }
        if (node.isArray()) {
            ArrayNode kept = json.createArrayNode();
            ObjectNode wrapper = json.createObjectNode();
            wrapper.put("truncated", true);
            wrapper.put("totalItems", node.size());
            wrapper.put("itemsReturned", 0);
            wrapper.set("items", kept);
            for (JsonNode item : node) {
                kept.add(item);
                wrapper.put("itemsReturned", kept.size());
                if (json.writeValueAsString(wrapper).length() > max) {
                    kept.remove(kept.size() - 1);
                    wrapper.put("itemsReturned", kept.size());
                    break;
                }
            }
            return json.writeValueAsString(wrapper);
        }
        throw new PlatformException(ErrorCode.MALFORMED_RESPONSE,
                "Response exceeds the " + max + " character limit; narrow the request");
    }

    private static String normalizeKey(String key) {
        return key.replaceAll("[^A-Za-z0-9]", "").toLowerCase(Locale.ROOT);
    }
}
