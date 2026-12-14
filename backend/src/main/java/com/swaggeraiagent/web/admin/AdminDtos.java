package com.swaggeraiagent.web.admin;

import com.swaggeraiagent.discovery.api.CredentialMode;
import com.swaggeraiagent.discovery.api.ServiceDescriptor;
import com.swaggeraiagent.ingestion.api.IngestionRunView;
import com.swaggeraiagent.registry.api.ApprovalDecision;
import com.swaggeraiagent.registry.api.ApprovalState;
import com.swaggeraiagent.registry.api.CapabilityVersionView;
import com.swaggeraiagent.registry.api.CapabilityView;
import com.swaggeraiagent.registry.api.Lifecycle;
import com.swaggeraiagent.registry.api.OperationContract;
import com.swaggeraiagent.registry.api.ReconciliationResult;
import com.swaggeraiagent.shared.domain.CapabilityId;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Request and response bodies of the administration API (string identifiers, no internal types). */
final class AdminDtos {

    private AdminDtos() {
    }

    record ServiceRequest(
            @NotBlank @Pattern(regexp = "^[a-z0-9][a-z0-9-]{1,62}$") String id,
            @NotBlank @Size(max = 120) String displayName,
            @NotBlank @Size(max = 500) String baseUrl,
            @NotBlank @Size(max = 200) String specPath,
            @NotBlank @Pattern(regexp = "^[a-z0-9][a-z0-9-]{1,62}$") String domain,
            @NotNull CredentialMode credentialMode,
            boolean enabled) {
    }

    record ServiceResponse(String id, String displayName, String baseUrl, String specPath, String domain,
                           CredentialMode credentialMode, boolean enabled, Instant updatedAt) {
        static ServiceResponse of(ServiceDescriptor s) {
            return new ServiceResponse(s.id().value(), s.displayName(), s.baseUrl().toString(), s.specPath(),
                    s.domain(), s.credentialMode(), s.enabled(), s.updatedAt());
        }
    }

    record DiffResponse(List<String> added, List<String> contractChanged, List<String> metadataChanged,
                        List<String> reactivated, List<String> removed, int unchanged) {
        static DiffResponse of(ReconciliationResult r) {
            return r == null ? null : new DiffResponse(ids(r.added()), ids(r.contractChanged()),
                    ids(r.metadataChanged()), ids(r.reactivated()), ids(r.removed()), r.unchanged());
        }

        private static List<String> ids(List<CapabilityId> ids) {
            return ids.stream().map(CapabilityId::value).toList();
        }
    }

    record IngestionRunResponse(UUID id, String serviceId, String triggeredBy, String status, Instant startedAt,
                                Instant finishedAt, DiffResponse diff, List<String> warnings, String error) {
        static IngestionRunResponse of(IngestionRunView r) {
            return new IngestionRunResponse(r.id(), r.serviceId().value(), r.triggeredBy(), r.status().name(),
                    r.startedAt(), r.finishedAt(), DiffResponse.of(r.diff()), r.warnings(), r.error());
        }
    }

    record CapabilityResponse(String id, String serviceId, String operationId, String domain, Lifecycle lifecycle,
                              ApprovalState approvalState, int currentVersion, Integer approvedVersion,
                              String riskLevel, String summary, String description, List<String> tags,
                              String method, String path, Instant updatedAt) {
        static CapabilityResponse of(CapabilityView c) {
            return new CapabilityResponse(c.id().value(), c.serviceId().value(), c.operationId(), c.domain(),
                    c.lifecycle(), c.approvalState(), c.currentVersion(), c.approvedVersion(), c.riskLevel().name(),
                    c.summary(), c.description(), c.tags(), c.method(), c.path(), c.updatedAt());
        }
    }

    record ParameterResponse(String name, String in, boolean required, String description, JsonNode schema) {
    }

    record ContractResponse(String method, String path, List<ParameterResponse> parameters,
                            JsonNode requestBodySchema, boolean requestBodyRequired, JsonNode responseSchema,
                            List<String> securitySchemes) {
        static ContractResponse of(OperationContract c, JsonMapper json) {
            return new ContractResponse(c.method(), c.pathTemplate(), c.parameters().stream()
                    .map(p -> new ParameterResponse(p.name(), p.location().name(), p.required(), p.description(),
                            json.readTree(p.schemaJson())))
                    .toList(),
                    c.requestBodySchemaJson() == null ? null : json.readTree(c.requestBodySchemaJson()),
                    c.requestBodyRequired(),
                    c.responseSchemaJson() == null ? null : json.readTree(c.responseSchemaJson()),
                    c.securitySchemes());
        }
    }

    record VersionResponse(int version, String contractHash, Instant createdAt, ContractResponse contract) {
        static VersionResponse of(CapabilityVersionView v, JsonMapper json) {
            return new VersionResponse(v.version(), v.contractHash(), v.createdAt(),
                    ContractResponse.of(v.contract(), json));
        }
    }

    record DecisionRequest(@Min(1) int version, @NotNull ApprovalDecision decision, @Size(max = 500) String reason) {
    }

    record RebuildResponse(int indexed) {
    }
}
