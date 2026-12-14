package com.swaggeraiagent.orchestration.api;

import com.swaggeraiagent.shared.domain.Caller;
import java.util.Objects;
import java.util.UUID;

/** One user message. {@code conversationId} is null to start a new conversation. */
public record ChatCommand(Caller caller, UUID conversationId, String message, String correlationId) {

    public ChatCommand {
        Objects.requireNonNull(caller, "caller");
        Objects.requireNonNull(message, "message");
    }
}
