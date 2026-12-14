package com.swaggeraiagent.orchestration.api;

import java.time.Instant;
import java.util.List;

/** Stored conversational message (user or assistant text only; tool payloads are never stored here). */
public record ConversationMessage(String role, String content, OutcomeStatus status, List<Evidence> evidence,
                                  Instant createdAt) {

    public ConversationMessage {
        evidence = evidence == null ? List.of() : List.copyOf(evidence);
    }
}
