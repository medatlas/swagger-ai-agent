package com.swaggeraiagent.discovery.application;

import com.swaggeraiagent.discovery.api.RegisterServiceCommand;
import com.swaggeraiagent.discovery.api.ServiceCatalog;
import com.swaggeraiagent.discovery.api.ServiceDescriptor;
import com.swaggeraiagent.discovery.domain.ServiceSource;
import com.swaggeraiagent.governance.api.AuditEvent;
import com.swaggeraiagent.governance.api.AuditRecorder;
import com.swaggeraiagent.shared.domain.ServiceId;
import com.swaggeraiagent.shared.error.ErrorCode;
import com.swaggeraiagent.shared.error.PlatformException;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class ServiceCatalogService implements ServiceCatalog {

    private final ServiceSourceRepository repository;
    private final AuditRecorder audit;
    private final Clock clock;

    ServiceCatalogService(ServiceSourceRepository repository, AuditRecorder audit, Clock clock) {
        this.repository = repository;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ServiceDescriptor> find(ServiceId id) {
        return repository.findById(id).map(ServiceCatalogService::toDescriptor);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ServiceDescriptor> listAll() {
        return repository.findAll().stream().map(ServiceCatalogService::toDescriptor).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ServiceDescriptor> listEnabled() {
        return repository.findAll().stream()
                .filter(ServiceSource::enabled)
                .map(ServiceCatalogService::toDescriptor)
                .toList();
    }

    @Override
    @Transactional
    public ServiceDescriptor register(RegisterServiceCommand command, String actor) {
        ServiceId id = parseId(command.id());
        if (repository.findById(id).isPresent()) {
            throw new PlatformException(ErrorCode.CONFLICT, "Service '" + id + "' is already registered");
        }
        ServiceSource source = ServiceSource.create(id, command.displayName(), command.baseUrl(),
                command.specPath(), command.domain(), command.credentialMode(), command.enabled(), clock.instant());
        repository.insert(source);
        audit.record(AuditEvent.admin("SERVICE_REGISTERED", actor, Map.of("serviceId", id.value(),
                "baseUrl", source.baseUrl().toString())));
        return toDescriptor(source);
    }

    @Override
    @Transactional
    public ServiceDescriptor update(ServiceId id, RegisterServiceCommand command, String actor) {
        ServiceSource existing = repository.findById(id)
                .orElseThrow(() -> PlatformException.notFound("Service '" + id + "'"));
        ServiceSource updated = existing.update(command.displayName(), command.baseUrl(), command.specPath(),
                command.domain(), command.credentialMode(), command.enabled(), clock.instant());
        repository.update(updated);
        audit.record(AuditEvent.admin("SERVICE_UPDATED", actor, Map.of("serviceId", id.value(),
                "baseUrl", updated.baseUrl().toString(), "enabled", updated.enabled())));
        return toDescriptor(updated);
    }

    private static ServiceId parseId(String raw) {
        try {
            return ServiceId.of(raw);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw PlatformException.validation("id must be lower-case letters, digits and hyphens (2-63 chars)");
        }
    }

    static ServiceDescriptor toDescriptor(ServiceSource s) {
        return new ServiceDescriptor(s.id(), s.displayName(), s.baseUrl(), s.specPath(), s.domain(),
                s.credentialMode(), s.enabled(), s.createdAt(), s.updatedAt());
    }
}
