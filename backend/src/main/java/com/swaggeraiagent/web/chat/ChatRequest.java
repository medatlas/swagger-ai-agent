package com.swaggeraiagent.web.chat;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** Chat message from the SPA. Omit {@code conversationId} to start a new conversation. */
public record ChatRequest(UUID conversationId, @NotBlank @Size(max = 4000) String message) {
}
