package com.swaggeraiagent.governance.application;

import com.swaggeraiagent.governance.api.AuditEvent;
import com.swaggeraiagent.governance.api.AuditRecorder;
import java.time.Clock;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes audit events in their own transaction so that a failed business transaction still leaves an audit trail
 * of the attempt.
 */
@Service
class AuditService implements AuditRecorder {

    /** MDC key shared with the HTTP correlation filter. */
    static final String CORRELATION_ID = "correlationId";

    private static final Logger log = LoggerFactory.getLogger("audit");

    private final AuditEventRepository repository;
    private final Clock clock;

    AuditService(AuditEventRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(AuditEvent event) {
        AuditEvent enriched = event.correlationId() != null ? event : new AuditEvent(event.type(), event.actor(),
                event.tenant(), MDC.get(CORRELATION_ID), event.capabilityId(), event.capabilityVersion(),
                event.outcome(), event.detail());
        repository.append(UUID.randomUUID(), clock.instant(), enriched);
        log.info("audit type={} actor={} outcome={} capability={} correlationId={}", enriched.type(),
                enriched.actor(), enriched.outcome(), enriched.capabilityId(), enriched.correlationId());
    }
}
