package com.swaggeraiagent.retrieval.api;

import com.swaggeraiagent.registry.api.ExecutableCapability;

/** An executable candidate with its retrieval score (retrieval evidence). */
public record RetrievedCapability(ExecutableCapability capability, double score) {
}
