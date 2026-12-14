package com.swaggeraiagent.ingestion.infrastructure;

import com.swaggeraiagent.ingestion.application.FetchedSpec;
import com.swaggeraiagent.ingestion.application.SpecFetcher;
import com.swaggeraiagent.shared.error.ErrorCode;
import com.swaggeraiagent.shared.error.PlatformException;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import org.springframework.stereotype.Component;

/**
 * Fetches specifications from administrator-registered URLs only. Redirects are not followed and the body size is
 * capped, so a source cannot steer the platform to other destinations or exhaust memory.
 */
@Component
class HttpSpecFetcher implements SpecFetcher {

    private final HttpClient client;
    private final IngestionProperties properties;

    HttpSpecFetcher(IngestionProperties properties) {
        this.properties = properties;
        this.client = HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    @Override
    public FetchedSpec fetch(URI specUri) {
        HttpRequest request = HttpRequest.newBuilder(specUri)
                .timeout(properties.readTimeout())
                .header("Accept", "application/json, application/yaml;q=0.9, */*;q=0.1")
                .GET()
                .build();
        try {
            HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = response.body()) {
                if (response.statusCode() != 200) {
                    throw new PlatformException(ErrorCode.SPEC_UNREACHABLE,
                            "Specification endpoint returned HTTP " + response.statusCode());
                }
                long max = properties.maxSpecSize().toBytes();
                byte[] bytes = body.readNBytes((int) Math.min(max + 1, Integer.MAX_VALUE));
                if (bytes.length > max) {
                    throw new PlatformException(ErrorCode.SPEC_INVALID, "Specification exceeds "
                            + properties.maxSpecSize());
                }
                return new FetchedSpec(new String(bytes, StandardCharsets.UTF_8),
                        response.headers().firstValue("Content-Type").orElse(""));
            }
        } catch (IOException e) {
            throw new PlatformException(ErrorCode.SPEC_UNREACHABLE, "Specification endpoint unreachable", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new PlatformException(ErrorCode.SPEC_UNREACHABLE, "Specification fetch interrupted", e);
        }
    }
}
