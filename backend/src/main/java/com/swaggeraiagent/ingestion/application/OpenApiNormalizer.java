package com.swaggeraiagent.ingestion.application;

import com.swaggeraiagent.registry.api.NormalizedOperation;
import com.swaggeraiagent.registry.api.OperationContract;
import com.swaggeraiagent.registry.api.ParameterLocation;
import com.swaggeraiagent.registry.api.ParameterSpec;
import com.swaggeraiagent.shared.domain.CapabilityId;
import com.swaggeraiagent.shared.domain.RiskLevel;
import com.swaggeraiagent.shared.error.ErrorCode;
import com.swaggeraiagent.shared.error.PlatformException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonPointer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * Converts an OpenAPI 3.x document into normalized, hashed operations.
 *
 * <ul>
 *   <li>Only local references ({@code #/...}) are resolved; external references are rejected so that ingestion
 *       never fetches arbitrary URLs.</li>
 *   <li>Schemas are converted to JSON Schema 2020-12 ({@code nullable}, boolean exclusive bounds) and stripped of
 *       examples, XML hints and vendor extensions, so sensitive examples never reach the index or the model.</li>
 *   <li>Operations without a valid {@code operationId}, with cookie parameters or non-JSON bodies are skipped
 *       with a warning; duplicate operation IDs fail the whole run.</li>
 * </ul>
 */
@Component
public class OpenApiNormalizer {

    private static final List<String> METHODS = List.of("get", "put", "post", "delete", "patch", "head", "options");
    private static final Set<String> STRIPPED_KEYWORDS = Set.of("example", "examples", "xml", "externalDocs",
            "discriminator", "nullable");
    private static final Set<String> SCHEMA_MAP_KEYWORDS = Set.of("properties", "patternProperties", "$defs",
            "dependentSchemas");
    private static final Set<String> SCHEMA_ARRAY_KEYWORDS = Set.of("allOf", "anyOf", "oneOf", "prefixItems");
    private static final Set<String> SCHEMA_KEYWORDS = Set.of("items", "additionalProperties", "not", "if", "then",
            "else", "contains", "propertyNames", "unevaluatedProperties", "unevaluatedItems");
    private static final int MAX_REF_DEPTH = 64;

    private final JsonMapper json = JsonMapper.builder().build();
    private final YAMLMapper yaml = YAMLMapper.builder().build();
    private final JsonNodeFactory nodes = JsonNodeFactory.instance;

    public ParsedSpec normalize(String document) {
        JsonNode root = parse(document);
        String version = text(root.get("openapi"));
        if (version == null || !version.startsWith("3.")) {
            throw new PlatformException(ErrorCode.SPEC_INVALID, "Only OpenAPI 3.x documents are supported");
        }
        JsonNode paths = root.get("paths");
        if (paths == null || !paths.isObject()) {
            throw new PlatformException(ErrorCode.SPEC_INVALID, "Document has no 'paths' object");
        }
        List<String> warnings = new ArrayList<>();
        List<NormalizedOperation> operations = new ArrayList<>();
        Set<String> operationIds = new HashSet<>();
        for (Map.Entry<String, JsonNode> pathEntry : paths.properties()) {
            String path = pathEntry.getKey();
            JsonNode pathItem = resolveReference(root, pathEntry.getValue());
            for (String method : METHODS) {
                JsonNode operation = pathItem.get(method);
                if (operation == null || !operation.isObject()) {
                    continue;
                }
                String operationId = text(operation.get("operationId"));
                String location = method.toUpperCase(Locale.ROOT) + " " + path;
                if (!CapabilityId.isValidOperationId(operationId)) {
                    warnings.add(location + ": skipped, missing or invalid operationId");
                    continue;
                }
                if (!operationIds.add(operationId)) {
                    throw new PlatformException(ErrorCode.SPEC_INVALID, "Duplicate operationId '" + operationId
                            + "' at " + location);
                }
                try {
                    operations.add(normalizeOperation(root, path, method, pathItem, operation, operationId));
                } catch (UnsupportedOperationShape e) {
                    warnings.add(location + " (" + operationId + "): skipped, " + e.getMessage());
                }
            }
        }
        String title = text(root.path("info").get("title"));
        return new ParsedSpec(title == null ? "" : title, operations, warnings);
    }

    private NormalizedOperation normalizeOperation(JsonNode root, String path, String method, JsonNode pathItem,
                                                   JsonNode operation, String operationId) {
        List<ParameterSpec> parameters = normalizeParameters(root, pathItem, operation);
        BodySchema body = normalizeRequestBody(root, operation);
        String responseSchema = normalizeResponse(root, operation);
        List<String> security = securitySchemes(root, operation);
        OperationContract contract = new OperationContract(method.toUpperCase(Locale.ROOT), path, parameters,
                body.schemaJson(), body.required(), responseSchema, security);

        String summary = trimToEmpty(text(operation.get("summary")));
        String description = trimToEmpty(text(operation.get("description")));
        List<String> tags = new ArrayList<>();
        operation.path("tags").forEach(t -> {
            if (t.isString()) {
                tags.add(t.stringValue());
            }
        });
        boolean deprecated = operation.path("deprecated").asBoolean(false);
        RiskLevel risk = classifyRisk(method, operation.get("x-ai-agent"));

        String contractHash = Hashing.sha256(canonicalContract(contract));
        String semanticHash = Hashing.sha256(String.join("\n", summary, description, String.join(",", tags),
                Boolean.toString(deprecated)));
        return new NormalizedOperation(operationId, summary, description, tags, deprecated, risk, contract,
                contractHash, semanticHash);
    }

    private List<ParameterSpec> normalizeParameters(JsonNode root, JsonNode pathItem, JsonNode operation) {
        Map<String, JsonNode> merged = new LinkedHashMap<>();
        for (JsonNode source : List.of(pathItem.path("parameters"), operation.path("parameters"))) {
            for (JsonNode raw : source) {
                JsonNode parameter = resolveReference(root, raw);
                merged.put(text(parameter.get("in")) + ":" + text(parameter.get("name")), parameter);
            }
        }
        List<ParameterSpec> result = new ArrayList<>();
        for (JsonNode parameter : merged.values()) {
            String name = text(parameter.get("name"));
            String in = text(parameter.get("in"));
            if (name == null || in == null) {
                throw new PlatformException(ErrorCode.SPEC_INVALID, "Parameter without name or location");
            }
            ParameterLocation location = switch (in) {
                case "path" -> ParameterLocation.PATH;
                case "query" -> ParameterLocation.QUERY;
                case "header" -> ParameterLocation.HEADER;
                default -> throw new UnsupportedOperationShape("unsupported parameter location '" + in + "'");
            };
            JsonNode schema = parameter.get("schema");
            if (schema == null && parameter.has("content")) {
                schema = firstJsonContentSchema(parameter.get("content"));
            }
            String schemaJson = schema == null ? "{\"type\":\"string\"}"
                    : canonicalJson(toJsonSchema(resolveDeep(root, schema, new ArrayDeque<>())));
            boolean required = location == ParameterLocation.PATH || parameter.path("required").asBoolean(false);
            result.add(new ParameterSpec(name, location, required,
                    trimToEmpty(text(parameter.get("description"))), schemaJson));
        }
        result.sort(Comparator.comparing((ParameterSpec p) -> p.location().ordinal()).thenComparing(ParameterSpec::name));
        return result;
    }

    private BodySchema normalizeRequestBody(JsonNode root, JsonNode operation) {
        JsonNode requestBody = operation.get("requestBody");
        if (requestBody == null) {
            return new BodySchema(null, false);
        }
        JsonNode resolved = resolveReference(root, requestBody);
        JsonNode schema = firstJsonContentSchema(resolved.get("content"));
        if (schema == null) {
            throw new UnsupportedOperationShape("request body has no JSON media type");
        }
        return new BodySchema(canonicalJson(toJsonSchema(resolveDeep(root, schema, new ArrayDeque<>()))),
                resolved.path("required").asBoolean(false));
    }

    private String normalizeResponse(JsonNode root, JsonNode operation) {
        JsonNode responses = operation.path("responses");
        for (Map.Entry<String, JsonNode> entry : new TreeMap<>(asMap(responses)).entrySet()) {
            if (!entry.getKey().startsWith("2")) {
                continue;
            }
            JsonNode schema = firstJsonContentSchema(resolveReference(root, entry.getValue()).get("content"));
            return schema == null ? null
                    : canonicalJson(toJsonSchema(resolveDeep(root, schema, new ArrayDeque<>())));
        }
        return null;
    }

    private static List<String> securitySchemes(JsonNode root, JsonNode operation) {
        JsonNode requirements = operation.has("security") ? operation.get("security") : root.path("security");
        Set<String> names = new TreeSet<>();
        requirements.forEach(requirement -> names.addAll(requirement.propertyNames()));
        return List.copyOf(names);
    }

    /**
     * HTTP method gives the baseline; {@code x-ai-agent} hints may only raise the level, never lower it.
     */
    static RiskLevel classifyRisk(String method, JsonNode hint) {
        RiskLevel baseline = switch (method) {
            case "get", "head", "options" -> RiskLevel.READ_ONLY;
            default -> RiskLevel.BUSINESS_CRITICAL_WRITE;
        };
        if (hint == null || !hint.isObject()) {
            return baseline;
        }
        if (hint.has("enabled") && !hint.path("enabled").asBoolean(true)) {
            return RiskLevel.RESTRICTED;
        }
        RiskLevel hinted = baseline;
        String operationType = text(hint.get("operation-type"));
        if ("WRITE".equalsIgnoreCase(operationType)) {
            hinted = RiskLevel.max(hinted, RiskLevel.LOW_RISK_WRITE);
        }
        String level = text(hint.get("risk-level"));
        if (level != null) {
            hinted = RiskLevel.max(hinted, switch (level.toUpperCase(Locale.ROOT)) {
                case "LOW", "MEDIUM" -> RiskLevel.LOW_RISK_WRITE;
                case "HIGH", "CRITICAL" -> RiskLevel.BUSINESS_CRITICAL_WRITE;
                case "RESTRICTED" -> RiskLevel.RESTRICTED;
                default -> RiskLevel.READ_ONLY;
            });
        }
        return hinted;
    }

    // ---------------------------------------------------------------- parsing and reference resolution

    private JsonNode parse(String document) {
        if (document == null || document.isBlank()) {
            throw new PlatformException(ErrorCode.SPEC_INVALID, "Empty OpenAPI document");
        }
        try {
            JsonNode root = document.stripLeading().startsWith("{") ? json.readTree(document)
                    : yaml.readTree(document);
            if (root == null || !root.isObject()) {
                throw new PlatformException(ErrorCode.SPEC_INVALID, "OpenAPI document must be an object");
            }
            return root;
        } catch (JacksonException e) {
            throw new PlatformException(ErrorCode.SPEC_INVALID, "OpenAPI document is not valid JSON or YAML", e);
        }
    }

    /** Resolves a single top-level {@code $ref} (parameters, request bodies, responses, path items). */
    private JsonNode resolveReference(JsonNode root, JsonNode node) {
        JsonNode current = node;
        Set<String> visited = new HashSet<>();
        while (current != null && current.isObject() && current.has("$ref")) {
            String ref = text(current.get("$ref"));
            if (!visited.add(ref)) {
                throw new PlatformException(ErrorCode.SPEC_INVALID, "Circular reference " + ref);
            }
            current = lookup(root, ref);
        }
        return current == null ? nodes.objectNode() : current;
    }

    /** Fully inlines local references in a schema; recursive structures are cut with an open object schema. */
    private JsonNode resolveDeep(JsonNode root, JsonNode node, Deque<String> stack) {
        if (stack.size() > MAX_REF_DEPTH) {
            throw new PlatformException(ErrorCode.SPEC_INVALID, "Schema nesting exceeds " + MAX_REF_DEPTH);
        }
        if (node.isObject() && node.has("$ref") && node.get("$ref").isString()) {
            String ref = node.get("$ref").stringValue();
            if (stack.contains(ref)) {
                ObjectNode open = nodes.objectNode();
                open.put("type", "object");
                open.put("description", "Recursive reference to " + ref.substring(ref.lastIndexOf('/') + 1));
                return open;
            }
            stack.push(ref);
            JsonNode resolved = resolveDeep(root, lookup(root, ref), stack);
            stack.pop();
            return resolved;
        }
        if (node.isObject()) {
            ObjectNode copy = nodes.objectNode();
            for (Map.Entry<String, JsonNode> e : node.properties()) {
                copy.set(e.getKey(), resolveDeep(root, e.getValue(), stack));
            }
            return copy;
        }
        if (node.isArray()) {
            ArrayNode copy = nodes.arrayNode();
            node.forEach(item -> copy.add(resolveDeep(root, item, stack)));
            return copy;
        }
        return node;
    }

    private static JsonNode lookup(JsonNode root, String ref) {
        if (ref == null || !ref.startsWith("#/")) {
            throw new PlatformException(ErrorCode.SPEC_INVALID, "Only local references are supported: " + ref);
        }
        JsonNode target = root.at(JsonPointer.compile(ref.substring(1)));
        if (target.isMissingNode()) {
            throw new PlatformException(ErrorCode.SPEC_INVALID, "Unresolvable reference " + ref);
        }
        return target;
    }

    /**
     * Picks the schema of the JSON media type. Wildcards ({@code *}{@code /*}, {@code application/*}) are accepted
     * only when no explicit JSON type is declared; Springdoc emits {@code *}{@code /*} by default for responses,
     * and ignoring it would silently disable response validation for those services.
     */
    private static JsonNode firstJsonContentSchema(JsonNode content) {
        if (content == null || !content.isObject()) {
            return null;
        }
        JsonNode wildcard = null;
        for (Map.Entry<String, JsonNode> media : content.properties()) {
            String type = media.getKey().toLowerCase(Locale.ROOT);
            if (type.startsWith("application/json") || type.contains("+json")) {
                return schemaOrEmpty(media.getValue());
            }
            if (wildcard == null && (type.equals("*/*") || type.equals("application/*"))) {
                wildcard = media.getValue();
            }
        }
        return wildcard == null ? null : schemaOrEmpty(wildcard);
    }

    private static JsonNode schemaOrEmpty(JsonNode mediaType) {
        JsonNode schema = mediaType.get("schema");
        return schema == null ? JsonNodeFactory.instance.objectNode() : schema;
    }

    // ---------------------------------------------------------------- JSON Schema conversion

    /** Converts an OpenAPI 3.0/3.1 schema object to a sanitized JSON Schema 2020-12 object. */
    JsonNode toJsonSchema(JsonNode schema) {
        if (!schema.isObject()) {
            return schema;
        }
        ObjectNode out = nodes.objectNode();
        for (Map.Entry<String, JsonNode> e : schema.properties()) {
            String key = e.getKey();
            JsonNode value = e.getValue();
            if (STRIPPED_KEYWORDS.contains(key) || key.startsWith("x-")) {
                continue;
            }
            if (SCHEMA_MAP_KEYWORDS.contains(key) && value.isObject()) {
                ObjectNode map = nodes.objectNode();
                value.properties().forEach(p -> map.set(p.getKey(), toJsonSchema(p.getValue())));
                out.set(key, map);
            } else if (SCHEMA_ARRAY_KEYWORDS.contains(key) && value.isArray()) {
                ArrayNode array = nodes.arrayNode();
                value.forEach(item -> array.add(toJsonSchema(item)));
                out.set(key, array);
            } else if (SCHEMA_KEYWORDS.contains(key)) {
                out.set(key, toJsonSchema(value));
            } else {
                out.set(key, value.deepCopy());
            }
        }
        convertExclusiveBound(out, "exclusiveMinimum", "minimum");
        convertExclusiveBound(out, "exclusiveMaximum", "maximum");
        if (schema.path("nullable").asBoolean(false) && out.has("type") && out.get("type").isString()) {
            ArrayNode types = nodes.arrayNode();
            types.add(out.get("type").stringValue());
            types.add("null");
            out.set("type", types);
        }
        return out;
    }

    /** OpenAPI 3.0 uses boolean exclusive bounds; JSON Schema 2020-12 uses numbers. */
    private static void convertExclusiveBound(ObjectNode schema, String exclusiveKey, String boundKey) {
        JsonNode exclusive = schema.get(exclusiveKey);
        if (exclusive == null || !exclusive.isBoolean()) {
            return;
        }
        schema.remove(exclusiveKey);
        if (exclusive.booleanValue() && schema.has(boundKey)) {
            schema.set(exclusiveKey, schema.remove(boundKey));
        }
    }

    // ---------------------------------------------------------------- canonical form and helpers

    private String canonicalContract(OperationContract contract) {
        ObjectNode node = nodes.objectNode();
        node.put("method", contract.method());
        node.put("path", contract.pathTemplate());
        ArrayNode params = node.putArray("parameters");
        for (ParameterSpec p : contract.parameters()) {
            ObjectNode param = params.addObject();
            param.put("name", p.name());
            param.put("in", p.location().name());
            param.put("required", p.required());
            param.set("schema", json.readTree(p.schemaJson()));
        }
        node.set("requestBody", contract.requestBodySchemaJson() == null ? nodes.nullNode()
                : json.readTree(contract.requestBodySchemaJson()));
        node.put("requestBodyRequired", contract.requestBodyRequired());
        node.set("response", contract.responseSchemaJson() == null ? nodes.nullNode()
                : json.readTree(contract.responseSchemaJson()));
        ArrayNode security = node.putArray("security");
        contract.securitySchemes().forEach(security::add);
        return canonicalJson(node);
    }

    /** Serializes with recursively sorted object keys so equal content always hashes equally. */
    String canonicalJson(JsonNode node) {
        return json.writeValueAsString(sortKeys(node));
    }

    private JsonNode sortKeys(JsonNode node) {
        if (node.isObject()) {
            ObjectNode sorted = nodes.objectNode();
            new TreeMap<>(asMap(node)).forEach((k, v) -> sorted.set(k, sortKeys(v)));
            return sorted;
        }
        if (node.isArray()) {
            ArrayNode array = nodes.arrayNode();
            node.forEach(item -> array.add(sortKeys(item)));
            return array;
        }
        return node;
    }

    private static Map<String, JsonNode> asMap(JsonNode node) {
        Map<String, JsonNode> map = new LinkedHashMap<>();
        if (node != null && node.isObject()) {
            node.properties().forEach(e -> map.put(e.getKey(), e.getValue()));
        }
        return map;
    }

    private static String text(JsonNode node) {
        return node != null && node.isString() ? node.stringValue() : null;
    }

    private static String trimToEmpty(String value) {
        return value == null ? "" : value.strip();
    }

    private record BodySchema(String schemaJson, boolean required) {
    }

    /** Signals an operation shape the pilot does not support; the operation is skipped with a warning. */
    private static final class UnsupportedOperationShape extends RuntimeException {
        UnsupportedOperationShape(String message) {
            super(message, null, false, false);
        }
    }
}
