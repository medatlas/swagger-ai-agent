package com.swaggeraiagent.web.admin;

import com.swaggeraiagent.indexing.api.IndexMaintenance;
import com.swaggeraiagent.registry.api.ApprovalState;
import com.swaggeraiagent.registry.api.CapabilityQuery;
import com.swaggeraiagent.registry.api.CapabilityRegistry;
import com.swaggeraiagent.registry.api.Lifecycle;
import com.swaggeraiagent.shared.domain.CapabilityId;
import com.swaggeraiagent.shared.domain.ServiceId;
import com.swaggeraiagent.shared.error.PlatformException;
import com.swaggeraiagent.web.admin.AdminDtos.CapabilityResponse;
import com.swaggeraiagent.web.admin.AdminDtos.DecisionRequest;
import com.swaggeraiagent.web.admin.AdminDtos.RebuildResponse;
import com.swaggeraiagent.web.admin.AdminDtos.VersionResponse;
import com.swaggeraiagent.web.support.CallerResolver;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

/** Capability review and approval, plus index maintenance (administrators only). */
@RestController
class AdminCapabilitiesController {

    private final CapabilityRegistry registry;
    private final IndexMaintenance index;
    private final CallerResolver callers;
    private final JsonMapper json;

    AdminCapabilitiesController(CapabilityRegistry registry, IndexMaintenance index, CallerResolver callers,
                                JsonMapper json) {
        this.registry = registry;
        this.index = index;
        this.callers = callers;
        this.json = json;
    }

    @GetMapping("/api/v1/admin/capabilities")
    List<CapabilityResponse> list(@RequestParam(required = false) String serviceId,
                                  @RequestParam(required = false) ApprovalState approvalState,
                                  @RequestParam(required = false) Lifecycle lifecycle,
                                  @RequestParam(defaultValue = "200") int limit) {
        CapabilityQuery query = new CapabilityQuery(serviceId == null ? null : ServiceId.of(serviceId),
                approvalState, lifecycle, Math.clamp(limit, 1, 500));
        return registry.list(query).stream().map(CapabilityResponse::of).toList();
    }

    @GetMapping("/api/v1/admin/capabilities/{id}")
    CapabilityResponse get(@PathVariable String id) {
        return registry.find(new CapabilityId(id)).map(CapabilityResponse::of)
                .orElseThrow(() -> PlatformException.notFound("Capability '" + id + "'"));
    }

    @GetMapping("/api/v1/admin/capabilities/{id}/versions")
    List<VersionResponse> versions(@PathVariable String id) {
        return registry.versions(new CapabilityId(id)).stream().map(v -> VersionResponse.of(v, json)).toList();
    }

    /** Approves or rejects an exact contract version; a stale version is rejected with 409. */
    @PostMapping("/api/v1/admin/capabilities/{id}/decisions")
    CapabilityResponse decide(@PathVariable String id, @Valid @RequestBody DecisionRequest request,
                              Authentication authentication) {
        String actor = callers.resolve(authentication).subject();
        return CapabilityResponse.of(registry.decide(new CapabilityId(id), request.version(), request.decision(),
                actor, request.reason()));
    }

    @PostMapping("/api/v1/admin/index/rebuild")
    RebuildResponse rebuild() {
        return new RebuildResponse(index.rebuild());
    }
}
