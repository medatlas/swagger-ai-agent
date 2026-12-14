package com.swaggeraiagent.execution.application;

import java.net.URI;
import java.util.Map;

/** Fully built, validated HTTP request. Constructed only by {@link HttpRequestFactory}. */
public record OutboundRequest(String method, URI uri, Map<String, String> headers, String jsonBody) {

    public OutboundRequest {
        headers = Map.copyOf(headers);
    }

    @Override
    public String toString() {
        return method + " " + uri;
    }
}
