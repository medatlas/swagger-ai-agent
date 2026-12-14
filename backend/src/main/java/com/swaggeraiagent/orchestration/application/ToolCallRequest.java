package com.swaggeraiagent.orchestration.application;

/** A tool call proposed by the model. All fields are untrusted. */
public record ToolCallRequest(String id, String name, String argumentsJson) {
}
