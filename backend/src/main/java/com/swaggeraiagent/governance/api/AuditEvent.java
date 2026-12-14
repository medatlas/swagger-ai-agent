package com.swaggeraiagent.governance.api;

import java.util.Map;
import java.util.Objects;

/**
 * Append-only audit record. {@code detail} must not contain secrets, tokens or raw downstream payloads.
 *
 * @param correlationId optional; filled from the current request context when absent
 */
public record AuditEvent(
        String type,
        String actor,
        String tenant,
        String correlationId,
        String capabilityId,
        Integer capabilityVersion,
        String outcome,
        Map<String, Object> detail) {

    public AuditEvent {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(actor, "actor");
        Objects.requireNonNull(outcome, "outcome");
        detail = detail == null ? Map.of() : Map.copyOf(detail);
    }

    public static AuditEvent admin(String type, String actor, Map<String, Object> detail) {
        return new AuditEvent(type, actor, null, null, null, null, "SUCCESS", detail);
    }

    public static AuditEvent system(String type, String outcome, Map<String, Object> detail) {
        return new AuditEvent(type, "system", null, null, null, null, outcome, detail);
    }
}
