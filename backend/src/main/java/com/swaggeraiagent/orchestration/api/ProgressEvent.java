package com.swaggeraiagent.orchestration.api;

/** User-facing progress update. Never contains model reasoning or tool payloads. */
public record ProgressEvent(Stage stage, String message) {

    /** Progress stages in the order they usually occur. */
    public enum Stage {
        RETRIEVING,
        TOOLS_SELECTED,
        THINKING,
        CALLING_TOOL,
        TOOL_COMPLETED,
        COMPOSING
    }
}
