package com.swaggeraiagent.governance.application;

import com.swaggeraiagent.governance.api.AuditEvent;
import java.time.Instant;
import java.util.UUID;

/** Outbound port for the append-only audit store. */
public interface AuditEventRepository {

    void append(UUID id, Instant occurredAt, AuditEvent event);
}
