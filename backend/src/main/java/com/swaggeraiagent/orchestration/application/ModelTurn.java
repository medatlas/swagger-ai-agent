package com.swaggeraiagent.orchestration.application;

import java.util.List;

/** One model response: final text and/or proposed tool calls, plus token usage. */
public record ModelTurn(String text, List<ToolCallRequest> toolCalls, int tokensUsed) {

    public ModelTurn {
        text = text == null ? "" : text;
        toolCalls = toolCalls == null ? List.of() : List.copyOf(toolCalls);
    }

    public boolean hasToolCalls() {
        return !toolCalls.isEmpty();
    }
}
