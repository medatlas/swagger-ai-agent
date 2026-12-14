package com.swaggeraiagent.registry.infrastructure;

import com.swaggeraiagent.registry.api.ApprovalDecision;
import com.swaggeraiagent.registry.application.ApprovalLog;
import com.swaggeraiagent.shared.domain.CapabilityId;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcApprovalLog implements ApprovalLog {

    private final JdbcClient jdbc;

    JdbcApprovalLog(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void append(CapabilityId id, int version, ApprovalDecision decision, String actor, String reason,
                       Instant at) {
        jdbc.sql("""
                insert into approval_decision (id, capability_id, version, decision, decided_by, reason, decided_at)
                values (:id, :capabilityId, :version, :decision, :actor, :reason, :at)
                """)
                .param("id", UUID.randomUUID())
                .param("capabilityId", id.value())
                .param("version", version)
                .param("decision", decision.name())
                .param("actor", actor)
                .param("reason", reason)
                .param("at", Timestamp.from(at))
                .update();
    }
}
