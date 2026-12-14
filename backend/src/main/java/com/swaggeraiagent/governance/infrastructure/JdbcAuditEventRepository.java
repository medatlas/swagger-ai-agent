package com.swaggeraiagent.governance.infrastructure;

import com.swaggeraiagent.governance.api.AuditEvent;
import com.swaggeraiagent.governance.application.AuditEventRepository;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

@Repository
class JdbcAuditEventRepository implements AuditEventRepository {

    private final JdbcClient jdbc;
    private final JsonMapper json;

    JdbcAuditEventRepository(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public void append(UUID id, Instant occurredAt, AuditEvent e) {
        jdbc.sql("""
                insert into audit_event (id, occurred_at, event_type, actor, tenant, correlation_id,
                                         capability_id, capability_version, outcome, detail)
                values (:id, :occurredAt, :type, :actor, :tenant, :correlationId,
                        :capabilityId, :capabilityVersion, :outcome, cast(:detail as jsonb))
                """)
                .param("id", id)
                .param("occurredAt", Timestamp.from(occurredAt))
                .param("type", e.type())
                .param("actor", e.actor())
                .param("tenant", e.tenant())
                .param("correlationId", e.correlationId())
                .param("capabilityId", e.capabilityId())
                .param("capabilityVersion", e.capabilityVersion())
                .param("outcome", e.outcome())
                .param("detail", json.writeValueAsString(e.detail()))
                .update();
    }
}
