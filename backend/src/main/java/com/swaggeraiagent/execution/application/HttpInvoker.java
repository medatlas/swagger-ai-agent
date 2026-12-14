package com.swaggeraiagent.execution.application;

/** Outbound HTTP port. Implementations must not follow redirects and must enforce timeouts and size limits. */
public interface HttpInvoker {

    /**
     * @throws com.swaggeraiagent.shared.error.PlatformException {@code UPSTREAM_TIMEOUT}, {@code UPSTREAM_FAILURE}
     *                                                           or {@code MALFORMED_RESPONSE} (too large)
     */
    HttpResult invoke(OutboundRequest request);
}
