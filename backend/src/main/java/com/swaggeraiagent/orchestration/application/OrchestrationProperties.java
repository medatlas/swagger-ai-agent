package com.swaggeraiagent.orchestration.application;

import java.time.Duration;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Budgets and domain profiles.
 *
 * @param maxSteps           maximum model round trips per chat turn
 * @param maxToolCalls       maximum tool executions per chat turn
 * @param timeout            wall-clock deadline per chat turn
 * @param maxTokens          token budget per chat turn
 * @param maxToolsPerRequest size of the dynamically retrieved tool set
 * @param historyMessages    prior user/assistant messages included as conversational memory
 * @param domainInstructions business domain to domain-agent instructions and vocabulary
 */
@ConfigurationProperties("agent.orchestration")
public record OrchestrationProperties(
        @DefaultValue("6") int maxSteps,
        @DefaultValue("8") int maxToolCalls,
        @DefaultValue("60s") Duration timeout,
        @DefaultValue("40000") int maxTokens,
        @DefaultValue("8") int maxToolsPerRequest,
        @DefaultValue("10") int historyMessages,
        @DefaultValue Map<String, String> domainInstructions) {

    public OrchestrationProperties {
        domainInstructions = domainInstructions == null ? Map.of() : Map.copyOf(domainInstructions);
    }
}
