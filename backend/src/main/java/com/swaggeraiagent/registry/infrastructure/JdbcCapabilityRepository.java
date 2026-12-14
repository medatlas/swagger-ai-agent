package com.swaggeraiagent.registry.infrastructure;

import com.swaggeraiagent.registry.api.CapabilityQuery;
import com.swaggeraiagent.registry.api.CapabilityVersionView;
import com.swaggeraiagent.registry.api.Lifecycle;
import com.swaggeraiagent.registry.api.OperationContract;
import com.swaggeraiagent.registry.application.CapabilityRepository;
import com.swaggeraiagent.registry.domain.Capability;
import com.swaggeraiagent.shared.domain.CapabilityId;
import com.swaggeraiagent.shared.domain.RiskLevel;
import com.swaggeraiagent.shared.domain.ServiceId;
import com.swaggeraiagent.shared.error.ErrorCode;
import com.swaggeraiagent.shared.error.PlatformException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
class JdbcCapabilityRepository implements CapabilityRepository {

    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() { };

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final ContractJsonCodec codec;

    JdbcCapabilityRepository(JdbcClient jdbc, JsonMapper json, ContractJsonCodec codec) {
        this.jdbc = jdbc;
        this.json = json;
        this.codec = codec;
    }

    @Override
    public Optional<Capability> findById(CapabilityId id) {
        return jdbc.sql("select * from capability where id = :id").param("id", id.value()).query(this::map)
                .optional();
    }

    @Override
    public List<Capability> findByService(ServiceId serviceId) {
        return jdbc.sql("select * from capability where service_id = :serviceId")
                .param("serviceId", serviceId.value()).query(this::map).list();
    }

    @Override
    public List<Capability> find(CapabilityQuery query) {
        List<String> where = new ArrayList<>();
        Map<String, Object> params = new HashMap<>();
        if (query.serviceId() != null) {
            where.add("service_id = :serviceId");
            params.put("serviceId", query.serviceId().value());
        }
        if (query.lifecycle() != null) {
            where.add("lifecycle = :lifecycle");
            params.put("lifecycle", query.lifecycle().name());
        }
        if (query.approvalState() != null) {
            where.add(switch (query.approvalState()) {
                case APPROVED -> "approved_version = current_version";
                case REJECTED -> "rejected_version = current_version";
                case PENDING_APPROVAL -> "(approved_version is distinct from current_version"
                        + " and rejected_version is distinct from current_version)";
            });
        }
        String sql = "select * from capability"
                + (where.isEmpty() ? "" : " where " + String.join(" and ", where))
                + " order by updated_at desc, id limit :limit";
        params.put("limit", query.limit());
        return jdbc.sql(sql).params(params).query(this::map).list();
    }

    @Override
    public List<Capability> findNotRemoved() {
        return jdbc.sql("select * from capability where lifecycle <> 'REMOVED' order by id").query(this::map).list();
    }

    @Override
    public void insert(Capability c) {
        jdbc.sql("""
                insert into capability (id, service_id, operation_id, domain, lifecycle, current_version,
                    approved_version, rejected_version, risk_level, summary, description, tags, method, path,
                    contract_hash, semantic_hash, created_at, updated_at, row_version)
                values (:id, :serviceId, :operationId, :domain, :lifecycle, :currentVersion, :approvedVersion,
                    :rejectedVersion, :riskLevel, :summary, :description, cast(:tags as jsonb), :method, :path,
                    :contractHash, :semanticHash, :createdAt, :updatedAt, 0)
                """)
                .params(columns(c))
                .update();
    }

    @Override
    public void update(Capability c) {
        int updated = jdbc.sql("""
                update capability set domain = :domain, lifecycle = :lifecycle, current_version = :currentVersion,
                    approved_version = :approvedVersion, rejected_version = :rejectedVersion,
                    risk_level = :riskLevel, summary = :summary, description = :description,
                    tags = cast(:tags as jsonb), method = :method, path = :path, contract_hash = :contractHash,
                    semantic_hash = :semanticHash, updated_at = :updatedAt, row_version = row_version + 1
                where id = :id and row_version = :rowVersion
                """)
                .params(columns(c))
                .param("rowVersion", c.rowVersion())
                .update();
        if (updated != 1) {
            throw new PlatformException(ErrorCode.CONFLICT, "Capability " + c.id() + " was modified concurrently");
        }
    }

    @Override
    public void insertVersion(CapabilityId id, int version, String contractHash, OperationContract contract,
                              Instant at) {
        jdbc.sql("""
                insert into capability_version (capability_id, version, contract_hash, contract, created_at)
                values (:id, :version, :hash, cast(:contract as jsonb), :createdAt)
                """)
                .param("id", id.value())
                .param("version", version)
                .param("hash", contractHash)
                .param("contract", codec.write(contract))
                .param("createdAt", Timestamp.from(at))
                .update();
    }

    @Override
    public Optional<OperationContract> findContract(CapabilityId id, int version) {
        return jdbc.sql("select contract from capability_version where capability_id = :id and version = :version")
                .param("id", id.value())
                .param("version", version)
                .query(String.class)
                .optional()
                .map(codec::read);
    }

    @Override
    public List<CapabilityVersionView> findVersions(CapabilityId id) {
        return jdbc.sql("""
                select version, contract_hash, contract, created_at from capability_version
                 where capability_id = :id order by version desc
                """)
                .param("id", id.value())
                .query((rs, row) -> new CapabilityVersionView(id, rs.getInt("version"),
                        rs.getString("contract_hash"), codec.read(rs.getString("contract")),
                        rs.getTimestamp("created_at").toInstant()))
                .list();
    }

    private Map<String, Object> columns(Capability c) {
        Map<String, Object> p = new HashMap<>();
        p.put("id", c.id().value());
        p.put("serviceId", c.id().serviceId().value());
        p.put("operationId", c.id().operationId());
        p.put("domain", c.domain());
        p.put("lifecycle", c.lifecycle().name());
        p.put("currentVersion", c.currentVersion());
        p.put("approvedVersion", c.approvedVersion());
        p.put("rejectedVersion", c.rejectedVersion());
        p.put("riskLevel", c.riskLevel().level());
        p.put("summary", c.summary());
        p.put("description", c.description());
        p.put("tags", json.writeValueAsString(c.tags()));
        p.put("method", c.method());
        p.put("path", c.path());
        p.put("contractHash", c.contractHash());
        p.put("semanticHash", c.semanticHash());
        p.put("createdAt", Timestamp.from(c.createdAt()));
        p.put("updatedAt", Timestamp.from(c.updatedAt()));
        return p;
    }

    private Capability map(ResultSet rs, int row) throws SQLException {
        return new Capability(
                new CapabilityId(rs.getString("id")),
                rs.getString("domain"),
                Lifecycle.valueOf(rs.getString("lifecycle")),
                rs.getInt("current_version"),
                rs.getObject("approved_version", Integer.class),
                rs.getObject("rejected_version", Integer.class),
                RiskLevel.fromLevel(rs.getInt("risk_level")),
                rs.getString("summary"),
                rs.getString("description"),
                json.readValue(rs.getString("tags"), STRING_LIST),
                rs.getString("method"),
                rs.getString("path"),
                rs.getString("contract_hash"),
                rs.getString("semantic_hash"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant(),
                rs.getLong("row_version"));
    }
}
