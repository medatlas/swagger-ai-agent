package com.swaggeraiagent.shared.domain;

import java.util.Objects;
import java.util.regex.Pattern;

/** Stable capability identifier: {@code <serviceId>.<operationId>}. */
public record CapabilityId(String value) {

    private static final Pattern OPERATION_ID = Pattern.compile("^[A-Za-z0-9_][A-Za-z0-9_.-]{0,127}$");

    public CapabilityId {
        Objects.requireNonNull(value, "capability id");
        int separator = value.indexOf('.');
        if (separator <= 0 || separator == value.length() - 1) {
            throw new IllegalArgumentException("Capability id must be '<serviceId>.<operationId>': " + value);
        }
        new ServiceId(value.substring(0, separator));
        if (!OPERATION_ID.matcher(value.substring(separator + 1)).matches()) {
            throw new IllegalArgumentException("Invalid operation id in capability id: " + value);
        }
    }

    public static CapabilityId of(ServiceId serviceId, String operationId) {
        return new CapabilityId(serviceId.value() + "." + operationId);
    }

    public static boolean isValidOperationId(String operationId) {
        return operationId != null && OPERATION_ID.matcher(operationId).matches();
    }

    public ServiceId serviceId() {
        return new ServiceId(value.substring(0, value.indexOf('.')));
    }

    public String operationId() {
        return value.substring(value.indexOf('.') + 1);
    }

    @Override
    public String toString() {
        return value;
    }
}
