package com.swaggeraiagent.execution.infrastructure;

import com.swaggeraiagent.execution.application.ExecutionProperties;
import com.swaggeraiagent.execution.application.HttpInvoker;
import com.swaggeraiagent.execution.application.HttpResult;
import com.swaggeraiagent.execution.application.OutboundRequest;
import com.swaggeraiagent.shared.error.ErrorCode;
import com.swaggeraiagent.shared.error.PlatformException;
import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import org.springframework.stereotype.Component;

/** JDK HTTP client adapter: never follows redirects, enforces connect/read timeouts and a response size cap. */
@Component
class JdkHttpInvoker implements HttpInvoker {

    private final HttpClient client;
    private final ExecutionProperties properties;

    JdkHttpInvoker(ExecutionProperties properties) {
        this.properties = properties;
        this.client = HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    @Override
    public HttpResult invoke(OutboundRequest request) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(request.uri()).timeout(properties.readTimeout());
        request.headers().forEach(builder::header);
        builder.method(request.method(), request.jsonBody() == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(request.jsonBody()));
        try {
            HttpResponse<InputStream> response = client.send(builder.build(),
                    HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = response.body()) {
                long max = properties.maxResponseSize().toBytes();
                byte[] bytes = body.readNBytes((int) Math.min(max + 1, Integer.MAX_VALUE));
                if (bytes.length > max) {
                    throw new PlatformException(ErrorCode.MALFORMED_RESPONSE,
                            "Response exceeds " + properties.maxResponseSize());
                }
                return new HttpResult(response.statusCode(),
                        response.headers().firstValue("Content-Type").orElse(""), bytes);
            }
        } catch (HttpTimeoutException e) {
            throw new PlatformException(ErrorCode.UPSTREAM_TIMEOUT, "Service did not respond in time", e);
        } catch (IOException e) {
            throw new PlatformException(ErrorCode.UPSTREAM_FAILURE, "Service is unreachable", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new PlatformException(ErrorCode.UPSTREAM_FAILURE, "Service call interrupted", e);
        }
    }
}
