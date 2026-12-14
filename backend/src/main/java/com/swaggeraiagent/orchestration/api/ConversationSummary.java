package com.swaggeraiagent.orchestration.api;

import java.time.Instant;
import java.util.UUID;

/** Conversation list entry. */
public record ConversationSummary(UUID id, String title, Instant updatedAt) {
}
