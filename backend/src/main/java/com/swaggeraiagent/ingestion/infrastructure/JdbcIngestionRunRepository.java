package com.swaggeraiagent.ingestion.infrastructure;

import com.swaggeraiagent.ingestion.api.IngestionRunView;
import com.swaggeraiagent.ingestion.api.IngestionStatus;
import com.swaggeraiagent.ingestion.application.IngestionRunRepository;
import com.swaggeraiagent.registry.api.ReconciliationResult;
import com.swaggeraiagent.shared.domain.ServiceId;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
class JdbcIngestionRunRepository implements IngestionRunRepository {

    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() { };

    private final JdbcClient jdbc;
    private final JsonMapper json;

    JdbcIngestionRunRepository(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public void save(IngestionRunView run) {
        jdbc.sql("""
                insert into ingestion_run (id, service_id, triggered_by, status, started_at, finished_at, spec_hash,
                                           diff, warnings, error)
                values (:id, :serviceId, :triggeredBy, :status, :startedAt, :finishedAt, :specHash,
                        cast(:diff as jsonb), cast(:warnings as jsonb), :error)
                """)
                .param("id", run.id())
                .param("serviceId", run.serviceId().value())
                .param("triggeredBy", run.triggeredBy())
                .param("status", run.status().name())
                .param("startedAt", Timestamp.from(run.startedAt()))
                .param("finishedAt", Timestamp.from(run.finishedAt()))
                .param("specHash", run.specHash())
                .param("diff", run.diff() == null ? null : json.writeValueAsString(run.diff()))
                .param("warnings", json.writeValueAsString(run.warnings()))
                .param("error", run.error())
                .update();
    }

    @Override
    public List<IngestionRunView> findRecent(ServiceId serviceId, int limit) {
        return jdbc.sql("select * from ingestion_run where service_id = :serviceId order by started_at desc limit :limit")
                .param("serviceId", serviceId.value())
                .param("limit", limit)
                .query(this::map)
                .list();
    }

    @Override
    public Optional<String> findLastSuccessfulSpecHash(ServiceId serviceId) {
        return jdbc.sql("""
                select spec_hash from ingestion_run
                 where service_id = :serviceId and status = 'SUCCEEDED'
                 order by started_at desc limit 1
                """)
                .param("serviceId", serviceId.value())
                .query(String.class)
                .optional();
    }

    private IngestionRunView map(ResultSet rs, int row) throws SQLException {
        String diff = rs.getString("diff");
        return new IngestionRunView(
                rs.getObject("id", UUID.class),
                ServiceId.of(rs.getString("service_id")),
                rs.getString("triggered_by"),
                IngestionStatus.valueOf(rs.getString("status")),
                rs.getTimestamp("started_at").toInstant(),
                rs.getTimestamp("finished_at").toInstant(),
                rs.getString("spec_hash"),
                diff == null ? null : json.readValue(diff, ReconciliationResult.class),
                json.readValue(rs.getString("warnings"), STRING_LIST),
                rs.getString("error"));
    }
}
