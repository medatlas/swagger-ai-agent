package com.swaggeraiagent.orchestration.application;

import java.util.List;

/** Provider-neutral conversation message used by the orchestration loop. */
public sealed interface AgentMessage {

    /** Text written by the end user. */
    record UserText(String text) implements AgentMessage {
    }

    /** Assistant text from earlier turns. */
    record AssistantText(String text) implements AgentMessage {
    }

    /** Assistant turn that requested tool calls. */
    record AssistantToolCalls(String text, List<ToolCallRequest> calls) implements AgentMessage {
        public AssistantToolCalls {
            calls = List.copyOf(calls);
        }
    }

    /** Results of the tool calls of the preceding assistant turn. */
    record ToolResults(List<ToolCallResult> results) implements AgentMessage {
        public ToolResults {
            results = List.copyOf(results);
        }
    }
}
