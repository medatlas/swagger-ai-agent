package com.swaggeraiagent.discovery.infrastructure;

import com.swaggeraiagent.discovery.api.CredentialMode;
import com.swaggeraiagent.discovery.application.ServiceSourceRepository;
import com.swaggeraiagent.discovery.domain.ServiceSource;
import com.swaggeraiagent.shared.domain.ServiceId;
import java.net.URI;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcServiceSourceRepository implements ServiceSourceRepository {

    private final JdbcClient jdbc;

    JdbcServiceSourceRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<ServiceSource> findById(ServiceId id) {
        return jdbc.sql("select * from service_source where id = :id")
                .param("id", id.value())
                .query(this::map)
                .optional();
    }

    @Override
    public List<ServiceSource> findAll() {
        return jdbc.sql("select * from service_source order by id").query(this::map).list();
    }

    @Override
    public void insert(ServiceSource s) {
        jdbc.sql("""
                insert into service_source
                  (id, display_name, base_url, spec_path, domain, credential_mode, enabled, created_at, updated_at)
                values (:id, :displayName, :baseUrl, :specPath, :domain, :credentialMode, :enabled, :createdAt, :updatedAt)
                """)
                .param("id", s.id().value())
                .param("displayName", s.displayName())
                .param("baseUrl", s.baseUrl().toString())
                .param("specPath", s.specPath())
                .param("domain", s.domain())
                .param("credentialMode", s.credentialMode().name())
                .param("enabled", s.enabled())
                .param("createdAt", Timestamp.from(s.createdAt()))
                .param("updatedAt", Timestamp.from(s.updatedAt()))
                .update();
    }

    @Override
    public void update(ServiceSource s) {
        jdbc.sql("""
                update service_source
                   set display_name = :displayName, base_url = :baseUrl, spec_path = :specPath, domain = :domain,
                       credential_mode = :credentialMode, enabled = :enabled, updated_at = :updatedAt
                 where id = :id
                """)
                .param("id", s.id().value())
                .param("displayName", s.displayName())
                .param("baseUrl", s.baseUrl().toString())
                .param("specPath", s.specPath())
                .param("domain", s.domain())
                .param("credentialMode", s.credentialMode().name())
                .param("enabled", s.enabled())
                .param("updatedAt", Timestamp.from(s.updatedAt()))
                .update();
    }

    private ServiceSource map(ResultSet rs, int row) throws SQLException {
        return new ServiceSource(
                ServiceId.of(rs.getString("id")),
                rs.getString("display_name"),
                URI.create(rs.getString("base_url")),
                rs.getString("spec_path"),
                rs.getString("domain"),
                CredentialMode.valueOf(rs.getString("credential_mode")),
                rs.getBoolean("enabled"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant());
    }
}
