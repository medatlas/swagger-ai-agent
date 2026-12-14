package com.swaggeraiagent.orchestration.application;

import java.util.List;

/**
 * Provider-neutral model port. Implementations must return proposed tool calls without executing them; the
 * orchestrator owns the loop.
 */
public interface AgentModelPort {

    /**
     * @throws com.swaggeraiagent.shared.error.PlatformException {@code MODEL_UNAVAILABLE} when no model is configured
     *                                                           or the provider call fails
     */
    ModelTurn next(String systemPrompt, List<AgentMessage> messages, List<ToolSpec> tools);
}
