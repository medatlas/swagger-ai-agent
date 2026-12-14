package com.swaggeraiagent.indexing.infrastructure;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param provider         {@code memory} (lexical, no external dependencies) or {@code qdrant} (Spring AI VectorStore)
 * @param syncInterval     outbox polling interval
 * @param embeddingModelId recorded on every vector so a model change can be detected and re-indexed
 */
@ConfigurationProperties("agent.index")
public record IndexProperties(
        @DefaultValue("memory") String provider,
        @DefaultValue("5s") Duration syncInterval,
        @DefaultValue("unspecified") String embeddingModelId) {
}
