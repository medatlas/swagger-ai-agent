package com.swaggeraiagent.orchestration.api;

import com.swaggeraiagent.shared.domain.Caller;
import java.util.List;
import java.util.UUID;

/** Published API of the orchestration module. Conversations are private to their owner. */
public interface AgentConversation {

    ChatOutcome send(ChatCommand command, ProgressListener listener);

    List<ConversationSummary> list(Caller caller);

    ConversationView get(Caller caller, UUID conversationId);
}
