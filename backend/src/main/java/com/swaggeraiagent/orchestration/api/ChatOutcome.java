package com.swaggeraiagent.orchestration.api;

import java.util.List;
import java.util.UUID;

/** Result of one chat turn with the evidence (operations used) behind it. */
public record ChatOutcome(
        UUID conversationId,
        OutcomeStatus status,
        String message,
        List<Evidence> evidence,
        int toolCalls,
        int tokensUsed) {

    public ChatOutcome {
        evidence = List.copyOf(evidence);
    }
}
