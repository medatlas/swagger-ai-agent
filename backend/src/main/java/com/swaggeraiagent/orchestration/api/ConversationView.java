package com.swaggeraiagent.orchestration.api;

import java.util.List;
import java.util.UUID;

/** A conversation with its messages, oldest first. */
public record ConversationView(UUID id, String title, List<ConversationMessage> messages) {
}
