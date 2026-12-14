package com.swaggeraiagent.ingestion.infrastructure;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

/**
 * @param schedule       cron expression for periodic reconciliation ("-" disables it)
 * @param connectTimeout connect timeout for specification fetches
 * @param readTimeout    total timeout for specification fetches
 * @param maxSpecSize    maximum accepted document size
 */
@ConfigurationProperties("agent.ingestion")
public record IngestionProperties(
        @DefaultValue("0 */15 * * * *") String schedule,
        @DefaultValue("5s") Duration connectTimeout,
        @DefaultValue("20s") Duration readTimeout,
        @DefaultValue("5MB") DataSize maxSpecSize) {
}
