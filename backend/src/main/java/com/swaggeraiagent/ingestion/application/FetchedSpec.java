package com.swaggeraiagent.ingestion.application;

/** Raw specification document as returned by the source. */
public record FetchedSpec(String content, String contentType) {
}
