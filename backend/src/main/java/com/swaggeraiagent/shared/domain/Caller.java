package com.swaggeraiagent.shared.domain;

import java.util.Objects;
import java.util.Set;

/**
 * The authenticated end user on whose behalf the platform acts. Built only from a validated token, never from
 * model output. The raw bearer token is kept for identity propagation and is never rendered by {@link #toString()}.
 */
public record Caller(String subject, String tenant, Set<String> roles, String bearerToken) {

    public Caller {
        Objects.requireNonNull(subject, "subject");
        Objects.requireNonNull(tenant, "tenant");
        roles = Set.copyOf(roles);
    }

    public boolean hasRole(String role) {
        return roles.contains(role);
    }

    @Override
    public String toString() {
        return "Caller[subject=" + subject + ", tenant=" + tenant + ", roles=" + roles + "]";
    }
}
