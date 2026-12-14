package com.swaggeraiagent.ingestion.application;

import java.net.URI;

/** Outbound port for retrieving OpenAPI documents from administrator-registered locations. */
public interface SpecFetcher {

    /**
     * @throws com.swaggeraiagent.shared.error.PlatformException {@code SPEC_UNREACHABLE} on any transport failure
     */
    FetchedSpec fetch(URI specUri);
}
