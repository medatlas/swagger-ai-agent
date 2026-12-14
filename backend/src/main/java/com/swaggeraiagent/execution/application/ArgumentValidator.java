package com.swaggeraiagent.execution.application;

import com.networknt.schema.Error;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import com.swaggeraiagent.registry.api.ExecutableCapability;
import com.swaggeraiagent.shared.domain.CapabilityRef;
import com.swaggeraiagent.shared.error.PlatformException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Validates untrusted tool arguments and downstream responses against JSON Schema 2020-12. */
@Component
class ArgumentValidator {

    private static final int MAX_REPORTED_ERRORS = 5;

    private final SchemaRegistry schemas = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12);
    private final Map<CapabilityRef, Schema> inputSchemas = new ConcurrentHashMap<>();
    private final Map<CapabilityRef, Schema> responseSchemas = new ConcurrentHashMap<>();
    private final ToolInputSchemaFactory schemaFactory;
    private final JsonMapper json;

    ArgumentValidator(ToolInputSchemaFactory schemaFactory, JsonMapper json) {
        this.schemaFactory = schemaFactory;
        this.json = json;
    }

    /** Parses and validates arguments; versions are immutable, so compiled schemas are cached per ref. */
    JsonNode validateArguments(ExecutableCapability capability, String argumentsJson) {
        JsonNode arguments;
        try {
            arguments = json.readTree(argumentsJson);
        } catch (JacksonException e) {
            throw PlatformException.validation("Tool arguments are not valid JSON");
        }
        if (arguments == null || !arguments.isObject()) {
            throw PlatformException.validation("Tool arguments must be a JSON object");
        }
        Schema schema = inputSchemas.computeIfAbsent(capability.ref(),
                ref -> schemas.getSchema(schemaFactory.build(capability.contract())));
        report("Invalid arguments", schema.validate(arguments));
        return arguments;
    }

    /** Returns violations of the declared response schema, or an empty list when none is declared. */
    List<String> validateResponse(ExecutableCapability capability, JsonNode body) {
        String responseSchema = capability.contract().responseSchemaJson();
        if (responseSchema == null) {
            return List.of();
        }
        Schema schema = responseSchemas.computeIfAbsent(capability.ref(),
                ref -> schemas.getSchema(json.readTree(responseSchema)));
        return schema.validate(body).stream().map(ArgumentValidator::describe).limit(MAX_REPORTED_ERRORS).toList();
    }

    private static void report(String prefix, List<Error> errors) {
        if (!errors.isEmpty()) {
            throw PlatformException.validation(prefix + ": " + errors.stream()
                    .limit(MAX_REPORTED_ERRORS)
                    .map(ArgumentValidator::describe)
                    .collect(Collectors.joining("; ")));
        }
    }

    private static String describe(Error error) {
        return error.getMessage();
    }
}
