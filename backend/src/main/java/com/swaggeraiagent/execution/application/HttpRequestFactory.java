package com.swaggeraiagent.execution.application;

import com.swaggeraiagent.discovery.api.CredentialMode;
import com.swaggeraiagent.discovery.api.ServiceDescriptor;
import com.swaggeraiagent.registry.api.ExecutableCapability;
import com.swaggeraiagent.registry.api.OperationContract;
import com.swaggeraiagent.registry.api.ParameterLocation;
import com.swaggeraiagent.registry.api.ParameterSpec;
import com.swaggeraiagent.shared.domain.Caller;
import com.swaggeraiagent.shared.error.ErrorCode;
import com.swaggeraiagent.shared.error.PlatformException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Deterministic request construction. The destination is always the administrator-registered base URL; the model
 * can only fill declared parameters, every value is percent-encoded, and the final URI is re-checked against the
 * allowlist so that no parameter value can change scheme, host, port or escape the base path.
 */
@Component
class HttpRequestFactory {

    private static final Pattern PATH_VARIABLE = Pattern.compile("\\{([^}/]+)}");
    private static final Set<String> RESERVED_HEADERS = Set.of("authorization", "cookie", "host", "content-length",
            "content-type", "transfer-encoding", "connection", "upgrade", "te", "trailer", "expect", "accept",
            "x-correlation-id");

    private final ExecutionProperties properties;
    private final JsonMapper json;

    HttpRequestFactory(ExecutionProperties properties, JsonMapper json) {
        this.properties = properties;
        this.json = json;
    }

    OutboundRequest build(ExecutableCapability capability, ServiceDescriptor service, JsonNode arguments,
                          Caller caller, String correlationId) {
        OperationContract contract = capability.contract();
        URI base = service.baseUrl();
        String path = expandPath(contract, arguments);
        String query = buildQuery(contract, arguments);
        String basePath = Objects.requireNonNullElse(base.getRawPath(), "/").replaceAll("/+$", "");
        URI uri = URI.create(base.getScheme() + "://" + base.getRawAuthority() + basePath + path
                + (query.isEmpty() ? "" : "?" + query));
        assertAllowedDestination(base, uri);

        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Accept", "application/json");
        if (correlationId != null) {
            headers.put("X-Correlation-Id", correlationId);
        }
        headers.put(properties.tenantHeader(), caller.tenant());
        for (ParameterSpec parameter : contract.parameters()) {
            if (parameter.location() == ParameterLocation.HEADER
                    && arguments.has(parameter.name())) {
                headers.put(safeHeaderName(parameter.name()), safeHeaderValue(scalar(parameter,
                        arguments.get(parameter.name()))));
            }
        }
        if (service.credentialMode() == CredentialMode.RELAY_USER_TOKEN) {
            if (caller.bearerToken() == null || caller.bearerToken().isBlank()) {
                throw new PlatformException(ErrorCode.FORBIDDEN, "No user token available for identity propagation");
            }
            headers.put("Authorization", "Bearer " + caller.bearerToken());
        }

        String body = null;
        if (contract.requestBodySchemaJson() != null) {
            JsonNode bodyNode = arguments.get(ToolInputSchemaFactory.bodyPropertyName(contract));
            if (bodyNode != null && !bodyNode.isNull()) {
                body = json.writeValueAsString(bodyNode);
                headers.put("Content-Type", "application/json");
            }
        }
        return new OutboundRequest(contract.method(), uri, headers, body);
    }

    private String expandPath(OperationContract contract, JsonNode arguments) {
        Matcher matcher = PATH_VARIABLE.matcher(contract.pathTemplate());
        StringBuilder path = new StringBuilder();
        while (matcher.find()) {
            String name = matcher.group(1);
            ParameterSpec parameter = contract.parameters().stream()
                    .filter(p -> p.name().equals(name)
                            && p.location() == ParameterLocation.PATH)
                    .findFirst()
                    .orElseThrow(() -> new PlatformException(ErrorCode.INTERNAL_ERROR,
                            "Path variable '" + name + "' is not declared in the contract"));
            JsonNode value = arguments.get(name);
            if (value == null || value.isNull()) {
                throw PlatformException.validation("Missing path parameter '" + name + "'");
            }
            String raw = scalar(parameter, value);
            if (raw.isEmpty() || raw.equals(".") || raw.equals("..")) {
                throw PlatformException.validation("Invalid value for path parameter '" + name + "'");
            }
            matcher.appendReplacement(path, Matcher.quoteReplacement(encode(raw)));
        }
        matcher.appendTail(path);
        return path.toString();
    }

    private String buildQuery(OperationContract contract, JsonNode arguments) {
        List<String> pairs = new ArrayList<>();
        for (ParameterSpec parameter : contract.parameters()) {
            if (parameter.location() != ParameterLocation.QUERY
                    || !arguments.has(parameter.name()) || arguments.get(parameter.name()).isNull()) {
                continue;
            }
            JsonNode value = arguments.get(parameter.name());
            if (value.isArray()) {
                for (JsonNode item : value) {
                    pairs.add(encode(parameter.name()) + "=" + encode(scalar(parameter, item)));
                }
            } else {
                pairs.add(encode(parameter.name()) + "=" + encode(scalar(parameter, value)));
            }
        }
        return String.join("&", pairs);
    }

    private void assertAllowedDestination(URI base, URI target) {
        boolean sameOrigin = Objects.equals(base.getScheme(), target.getScheme())
                && Objects.equals(base.getHost(), target.getHost())
                && base.getPort() == target.getPort();
        String normalizedPath = Objects.requireNonNullElse(target.normalize().getRawPath(), "");
        String basePath = Objects.requireNonNullElse(base.getRawPath(), "/");
        boolean withinBase = normalizedPath.equals(basePath.replaceAll("/+$", ""))
                || normalizedPath.startsWith(basePath.endsWith("/") ? basePath : basePath + "/");
        boolean hostAllowed = properties.allowedHosts().isEmpty()
                || properties.allowedHosts().contains(target.getHost().toLowerCase(Locale.ROOT));
        if (!sameOrigin || !withinBase || !hostAllowed) {
            throw new PlatformException(ErrorCode.DESTINATION_NOT_ALLOWED,
                    "Destination is outside the registered base URL or allowlist");
        }
    }

    private static String scalar(ParameterSpec parameter, JsonNode value) {
        if (value.isObject() || value.isArray()) {
            throw PlatformException.validation("Parameter '" + parameter.name() + "' must be a scalar value");
        }
        return value.isString() ? value.stringValue() : value.toString();
    }

    private static String safeHeaderName(String name) {
        if (RESERVED_HEADERS.contains(name.toLowerCase(Locale.ROOT)) || name.toLowerCase(Locale.ROOT).startsWith("proxy-")
                || name.toLowerCase(Locale.ROOT).startsWith("x-forwarded") || !name.matches("^[A-Za-z0-9-]+$")) {
            throw new PlatformException(ErrorCode.POLICY_DENIED, "Header '" + name + "' cannot be set by tools");
        }
        return name;
    }

    private static String safeHeaderValue(String value) {
        if (value.chars().anyMatch(c -> c == '\r' || c == '\n' || c == 0)) {
            throw PlatformException.validation("Header values must not contain control characters");
        }
        return value;
    }

    /** RFC 3986 percent-encoding: everything except unreserved characters is encoded, including '/'. */
    static String encode(String value) {
        StringBuilder out = new StringBuilder();
        for (byte b : value.getBytes(StandardCharsets.UTF_8)) {
            int c = b & 0xFF;
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                    || c == '-' || c == '.' || c == '_' || c == '~') {
                out.append((char) c);
            } else {
                out.append('%').append(Character.toUpperCase(Character.forDigit(c >> 4, 16)))
                        .append(Character.toUpperCase(Character.forDigit(c & 0xF, 16)));
            }
        }
        return out.toString();
    }
}
