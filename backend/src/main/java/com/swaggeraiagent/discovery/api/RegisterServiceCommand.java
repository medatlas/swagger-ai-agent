package com.swaggeraiagent.discovery.api;

/** Administrator request to register or update a service source. */
public record RegisterServiceCommand(
        String id,
        String displayName,
        String baseUrl,
        String specPath,
        String domain,
        CredentialMode credentialMode,
        boolean enabled) {
}
