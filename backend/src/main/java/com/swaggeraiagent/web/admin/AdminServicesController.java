package com.swaggeraiagent.web.admin;

import com.swaggeraiagent.discovery.api.RegisterServiceCommand;
import com.swaggeraiagent.discovery.api.ServiceCatalog;
import com.swaggeraiagent.ingestion.api.IngestionApi;
import com.swaggeraiagent.shared.domain.ServiceId;
import com.swaggeraiagent.web.admin.AdminDtos.IngestionRunResponse;
import com.swaggeraiagent.web.admin.AdminDtos.ServiceRequest;
import com.swaggeraiagent.web.admin.AdminDtos.ServiceResponse;
import com.swaggeraiagent.web.support.CallerResolver;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Service registration and ingestion (administrators only). */
@RestController
@RequestMapping("/api/v1/admin/services")
class AdminServicesController {

    private final ServiceCatalog catalog;
    private final IngestionApi ingestion;
    private final CallerResolver callers;

    AdminServicesController(ServiceCatalog catalog, IngestionApi ingestion, CallerResolver callers) {
        this.catalog = catalog;
        this.ingestion = ingestion;
        this.callers = callers;
    }

    @GetMapping
    List<ServiceResponse> list() {
        return catalog.listAll().stream().map(ServiceResponse::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ServiceResponse register(@Valid @RequestBody ServiceRequest request, Authentication authentication) {
        return ServiceResponse.of(catalog.register(toCommand(request), actor(authentication)));
    }

    @PutMapping("/{id}")
    ServiceResponse update(@PathVariable String id, @Valid @RequestBody ServiceRequest request,
                           Authentication authentication) {
        return ServiceResponse.of(catalog.update(ServiceId.of(id), toCommand(request), actor(authentication)));
    }

    @PostMapping("/{id}/ingestions")
    IngestionRunResponse ingest(@PathVariable String id, Authentication authentication) {
        return IngestionRunResponse.of(ingestion.trigger(ServiceId.of(id), actor(authentication)));
    }

    @GetMapping("/{id}/ingestions")
    List<IngestionRunResponse> runs(@PathVariable String id, @RequestParam(defaultValue = "20") int limit) {
        return ingestion.recentRuns(ServiceId.of(id), limit).stream().map(IngestionRunResponse::of).toList();
    }

    private String actor(Authentication authentication) {
        return callers.resolve(authentication).subject();
    }

    private static RegisterServiceCommand toCommand(ServiceRequest r) {
        return new RegisterServiceCommand(r.id(), r.displayName(), r.baseUrl(), r.specPath(), r.domain(),
                r.credentialMode(), r.enabled());
    }
}
