package com.swaggeraiagent.orchestration.infrastructure;

import com.swaggeraiagent.orchestration.api.ConversationMessage;
import com.swaggeraiagent.orchestration.api.ConversationSummary;
import com.swaggeraiagent.orchestration.api.Evidence;
import com.swaggeraiagent.orchestration.api.OutcomeStatus;
import com.swaggeraiagent.orchestration.application.ConversationRepository;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
class JdbcConversationRepository implements ConversationRepository {

    private static final TypeReference<List<Evidence>> EVIDENCE_LIST = new TypeReference<>() { };

    private final JdbcClient jdbc;
    private final JsonMapper json;

    JdbcConversationRepository(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public Optional<ConversationRecord> find(UUID id) {
        return jdbc.sql("select id, owner, tenant, title from conversation where id = :id")
                .param("id", id)
                .query((rs, row) -> new ConversationRecord(rs.getObject("id", UUID.class), rs.getString("owner"),
                        rs.getString("tenant"), rs.getString("title")))
                .optional();
    }

    @Override
    public void create(ConversationRecord c, Instant at) {
        jdbc.sql("""
                insert into conversation (id, owner, tenant, title, created_at, updated_at)
                values (:id, :owner, :tenant, :title, :at, :at)
                """)
                .param("id", c.id())
                .param("owner", c.owner())
                .param("tenant", c.tenant())
                .param("title", c.title())
                .param("at", Timestamp.from(at))
                .update();
    }

    @Override
    @Transactional
    public void append(UUID conversationId, ConversationMessage m) {
        jdbc.sql("""
                insert into conversation_message (conversation_id, role, content, status, evidence, created_at)
                values (:conversationId, :role, :content, :status, cast(:evidence as jsonb), :createdAt)
                """)
                .param("conversationId", conversationId)
                .param("role", m.role())
                .param("content", m.content())
                .param("status", m.status() == null ? null : m.status().name())
                .param("evidence", json.writeValueAsString(m.evidence()))
                .param("createdAt", Timestamp.from(m.createdAt()))
                .update();
        jdbc.sql("update conversation set updated_at = :at where id = :id")
                .param("id", conversationId)
                .param("at", Timestamp.from(m.createdAt()))
                .update();
    }

    @Override
    public List<ConversationMessage> recentMessages(UUID conversationId, int limit) {
        List<ConversationMessage> newestFirst = new ArrayList<>(jdbc.sql("""
                select role, content, status, evidence, created_at from conversation_message
                 where conversation_id = :id order by id desc limit :limit
                """)
                .param("id", conversationId)
                .param("limit", limit)
                .query((rs, row) -> new ConversationMessage(rs.getString("role"), rs.getString("content"),
                        rs.getString("status") == null ? null : OutcomeStatus.valueOf(rs.getString("status")),
                        json.readValue(rs.getString("evidence"), EVIDENCE_LIST),
                        rs.getTimestamp("created_at").toInstant()))
                .list());
        Collections.reverse(newestFirst);
        return newestFirst;
    }

    @Override
    public List<ConversationSummary> listByOwner(String owner, String tenant, int limit) {
        return jdbc.sql("""
                select id, title, updated_at from conversation
                 where owner = :owner and tenant = :tenant order by updated_at desc limit :limit
                """)
                .param("owner", owner)
                .param("tenant", tenant)
                .param("limit", limit)
                .query((rs, row) -> new ConversationSummary(rs.getObject("id", UUID.class), rs.getString("title"),
                        rs.getTimestamp("updated_at").toInstant()))
                .list();
    }
}
