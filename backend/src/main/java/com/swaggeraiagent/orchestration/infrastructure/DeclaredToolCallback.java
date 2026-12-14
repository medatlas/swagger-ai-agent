package com.swaggeraiagent.orchestration.infrastructure;

import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

/**
 * Declaration-only tool: it tells the model what it may call, but cannot be executed by the framework. Execution
 * always goes through the governed executor via the orchestrator's own loop.
 */
final class DeclaredToolCallback implements ToolCallback {

    private final ToolDefinition definition;

    DeclaredToolCallback(String name, String description, String inputSchema) {
        this.definition = ToolDefinition.builder().name(name).description(description).inputSchema(inputSchema)
                .build();
    }

    @Override
    public ToolDefinition getToolDefinition() {
        return definition;
    }

    @Override
    public String call(String toolInput) {
        throw new IllegalStateException("Tool '" + definition.name()
                + "' is executed by the governed executor, not by the framework");
    }
}
