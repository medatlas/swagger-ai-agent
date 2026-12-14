package com.swaggeraiagent.registry.application;

import com.swaggeraiagent.registry.api.IndexChange;
import com.swaggeraiagent.shared.domain.CapabilityId;
import java.time.Instant;
import java.util.List;

/** Transactional outbox: written in the same transaction as registry changes, consumed by the indexer. */
public interface IndexOutbox {

    void enqueue(CapabilityId id, Instant at);

    List<IndexChange> pending(int limit);

    void markDone(long changeId, Instant at);

    void markFailed(long changeId, String error);
}
