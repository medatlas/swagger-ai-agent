package com.swaggeraiagent.shared.domain;

import java.util.Objects;
import java.util.regex.Pattern;

/** Stable, administrator-assigned identifier of a registered service, e.g. {@code order-service}. */
public record ServiceId(String value) {

    private static final Pattern FORMAT = Pattern.compile("^[a-z0-9][a-z0-9-]{1,62}$");

    public ServiceId {
        Objects.requireNonNull(value, "service id");
        if (!FORMAT.matcher(value).matches()) {
            throw new IllegalArgumentException("Service id must match " + FORMAT.pattern() + ": " + value);
        }
    }

    public static ServiceId of(String value) {
        return new ServiceId(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
