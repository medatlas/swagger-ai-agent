package com.swaggeraiagent.registry.infrastructure;

import com.swaggeraiagent.registry.api.IndexChange;
import com.swaggeraiagent.registry.application.IndexOutbox;
import com.swaggeraiagent.shared.domain.CapabilityId;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcIndexOutbox implements IndexOutbox {

    /** Entries failing this many times stop being retried and surface in index-drift monitoring. */
    static final int MAX_ATTEMPTS = 10;

    private final JdbcClient jdbc;

    JdbcIndexOutbox(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void enqueue(CapabilityId id, Instant at) {
        jdbc.sql("insert into index_outbox (capability_id, created_at, attempts) values (:id, :at, 0)")
                .param("id", id.value())
                .param("at", Timestamp.from(at))
                .update();
    }

    @Override
    public List<IndexChange> pending(int limit) {
        return jdbc.sql("""
                select id, capability_id, attempts from index_outbox
                 where processed_at is null and attempts < :maxAttempts
                 order by id limit :limit
                """)
                .param("maxAttempts", MAX_ATTEMPTS)
                .param("limit", limit)
                .query((rs, row) -> new IndexChange(rs.getLong("id"), new CapabilityId(rs.getString("capability_id")),
                        rs.getInt("attempts")))
                .list();
    }

    @Override
    public void markDone(long changeId, Instant at) {
        jdbc.sql("update index_outbox set processed_at = :at, last_error = null where id = :id")
                .param("id", changeId)
                .param("at", Timestamp.from(at))
                .update();
    }

    @Override
    public void markFailed(long changeId, String error) {
        jdbc.sql("update index_outbox set attempts = attempts + 1, last_error = :error where id = :id")
                .param("id", changeId)
                .param("error", error)
                .update();
    }
}
