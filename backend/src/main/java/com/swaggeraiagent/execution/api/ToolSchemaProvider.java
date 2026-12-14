package com.swaggeraiagent.execution.api;

import com.swaggeraiagent.registry.api.ExecutableCapability;

/** Builds the JSON Schema of a tool's arguments from the registry contract. */
public interface ToolSchemaProvider {

    String inputSchema(ExecutableCapability capability);
}
