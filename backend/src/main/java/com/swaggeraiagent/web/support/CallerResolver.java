package com.swaggeraiagent.web.support;

import com.swaggeraiagent.shared.domain.Caller;
import com.swaggeraiagent.shared.error.ErrorCode;
import com.swaggeraiagent.shared.error.PlatformException;
import com.swaggeraiagent.web.config.SecurityProperties;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/** Builds the {@link Caller} from the validated JWT only. Tokens without a tenant are rejected (fail closed). */
@Component
public class CallerResolver {

    private final SecurityProperties properties;

    public CallerResolver(SecurityProperties properties) {
        this.properties = properties;
    }

    public Caller resolve(Authentication authentication) {
        if (!(authentication instanceof JwtAuthenticationToken token)) {
            throw new PlatformException(ErrorCode.FORBIDDEN, "A bearer token is required");
        }
        Jwt jwt = token.getToken();
        String tenant = jwt.getClaimAsString(properties.tenantClaim());
        if (tenant == null || tenant.isBlank()) {
            throw new PlatformException(ErrorCode.FORBIDDEN, "Token has no tenant claim");
        }
        Set<String> roles = token.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(a -> a.startsWith("ROLE_"))
                .map(a -> a.substring("ROLE_".length()))
                .collect(Collectors.toUnmodifiableSet());
        String username = jwt.hasClaim("preferred_username") ? jwt.getClaimAsString("preferred_username")
                : jwt.getSubject();
        return new Caller(username, tenant, roles, jwt.getTokenValue());
    }
}
