package com.swaggeraiagent.discovery.domain;

import com.swaggeraiagent.discovery.api.CredentialMode;
import com.swaggeraiagent.shared.domain.ServiceId;
import com.swaggeraiagent.shared.error.PlatformException;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * A registered service source. The base URL is the only destination the execution engine will ever call for this
 * service, so it is validated strictly here.
 */
public record ServiceSource(
        ServiceId id,
        String displayName,
        URI baseUrl,
        String specPath,
        String domain,
        CredentialMode credentialMode,
        boolean enabled,
        Instant createdAt,
        Instant updatedAt) {

    private static final Pattern DOMAIN = Pattern.compile("^[a-z0-9][a-z0-9-]{1,62}$");
    private static final Pattern SPEC_PATH = Pattern.compile("^/[A-Za-z0-9/_.{}-]*$");

    public ServiceSource {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(credentialMode, "credentialMode");
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
        if (displayName == null || displayName.isBlank() || displayName.length() > 120) {
            throw PlatformException.validation("displayName is required (max 120 characters)");
        }
        validateBaseUrl(baseUrl);
        if (specPath == null || !SPEC_PATH.matcher(specPath).matches() || specPath.contains("..")) {
            throw PlatformException.validation("specPath must be an absolute path such as /v3/api-docs");
        }
        if (domain == null || !DOMAIN.matcher(domain).matches()) {
            throw PlatformException.validation("domain must match " + DOMAIN.pattern());
        }
    }

    public static ServiceSource create(ServiceId id, String displayName, String baseUrl, String specPath,
                                       String domain, CredentialMode mode, boolean enabled, Instant now) {
        return new ServiceSource(id, displayName, parseBaseUrl(baseUrl), specPath, domain, mode, enabled, now, now);
    }

    public ServiceSource update(String displayName, String baseUrl, String specPath, String domain,
                                CredentialMode mode, boolean enabled, Instant now) {
        return new ServiceSource(id, displayName, parseBaseUrl(baseUrl), specPath, domain, mode, enabled,
                createdAt, now);
    }

    static URI parseBaseUrl(String raw) {
        if (raw == null || raw.isBlank()) {
            throw PlatformException.validation("baseUrl is required");
        }
        try {
            String normalized = raw.endsWith("/") ? raw : raw + "/";
            return new URI(normalized).normalize();
        } catch (URISyntaxException e) {
            throw PlatformException.validation("baseUrl is not a valid URI");
        }
    }

    private static void validateBaseUrl(URI uri) {
        Objects.requireNonNull(uri, "baseUrl");
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) {
            throw PlatformException.validation("baseUrl must use http or https");
        }
        if (uri.getHost() == null || uri.getRawUserInfo() != null || uri.getRawQuery() != null
                || uri.getRawFragment() != null) {
            throw PlatformException.validation("baseUrl must have a host and no user info, query or fragment");
        }
    }
}
