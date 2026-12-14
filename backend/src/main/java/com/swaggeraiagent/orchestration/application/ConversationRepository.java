package com.swaggeraiagent.orchestration.application;

import com.swaggeraiagent.orchestration.api.ConversationMessage;
import com.swaggeraiagent.orchestration.api.ConversationSummary;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Outbound port for conversational memory (kept separate from execution audit state). */
public interface ConversationRepository {

    /** Stored conversation header. */
    record ConversationRecord(UUID id, String owner, String tenant, String title) {
    }

    Optional<ConversationRecord> find(UUID id);

    void create(ConversationRecord conversation, Instant at);

    void append(UUID conversationId, ConversationMessage message);

    List<ConversationMessage> recentMessages(UUID conversationId, int limit);

    List<ConversationSummary> listByOwner(String owner, String tenant, int limit);
}
