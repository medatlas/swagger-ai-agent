package com.swaggeraiagent.demo.support;

import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Reads the caller's tenant from the relayed JWT; a token without a tenant is rejected. */
@Component
public class TenantResolver {

    private final String claim;

    public TenantResolver(DemoProperties properties) {
        this.claim = properties.tenantClaim();
    }

    public String tenantOf(Jwt jwt) {
        String tenant = jwt == null ? null : jwt.getClaimAsString(claim);
        if (tenant == null || tenant.isBlank()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Token has no tenant");
        }
        return tenant;
    }
}
