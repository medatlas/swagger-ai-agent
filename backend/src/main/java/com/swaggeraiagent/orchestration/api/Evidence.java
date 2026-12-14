package com.swaggeraiagent.orchestration.api;

/** Provenance of one tool call behind an answer. Contains no payload data. */
public record Evidence(
        String capabilityId,
        int version,
        String serviceId,
        String operationId,
        String summary,
        boolean success,
        int httpStatus,
        String errorCode,
        long durationMs) {
}
