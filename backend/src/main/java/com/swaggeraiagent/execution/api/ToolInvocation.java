package com.swaggeraiagent.execution.api;

import com.swaggeraiagent.shared.domain.CapabilityRef;
import com.swaggeraiagent.shared.domain.Caller;
import java.util.Objects;

/** A request to execute one capability version. Arguments are untrusted (they usually come from the model). */
public record ToolInvocation(Caller caller, CapabilityRef ref, String argumentsJson, String correlationId) {

    public ToolInvocation {
        Objects.requireNonNull(caller, "caller");
        Objects.requireNonNull(ref, "ref");
        argumentsJson = argumentsJson == null || argumentsJson.isBlank() ? "{}" : argumentsJson;
    }
}
