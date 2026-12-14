package com.swaggeraiagent.discovery.api;

import com.swaggeraiagent.shared.domain.ServiceId;
import java.net.URI;
import java.time.Instant;

/** Published, read-only view of a registered service source. */
public record ServiceDescriptor(
        ServiceId id,
        String displayName,
        URI baseUrl,
        String specPath,
        String domain,
        CredentialMode credentialMode,
        boolean enabled,
        Instant createdAt,
        Instant updatedAt) {

    public URI specUri() {
        return baseUrl.resolve(specPath);
    }
}
