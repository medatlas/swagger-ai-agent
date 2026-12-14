package com.swaggeraiagent.orchestration.application;

/** Result returned to the model for one tool call. */
public record ToolCallResult(String id, String name, String contentJson) {
}
