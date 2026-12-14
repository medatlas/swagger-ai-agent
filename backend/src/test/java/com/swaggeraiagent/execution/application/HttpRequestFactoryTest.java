package com.swaggeraiagent.execution.application;

import static com.swaggeraiagent.support.Fixtures.alice;
import static com.swaggeraiagent.support.Fixtures.executableOrders;
import static com.swaggeraiagent.support.Fixtures.orderServiceDescriptor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swaggeraiagent.discovery.api.CredentialMode;
import com.swaggeraiagent.discovery.api.ServiceDescriptor;
import com.swaggeraiagent.registry.api.ExecutableCapability;
import com.swaggeraiagent.registry.api.OperationContract;
import com.swaggeraiagent.registry.api.ParameterLocation;
import com.swaggeraiagent.registry.api.ParameterSpec;
import com.swaggeraiagent.shared.error.ErrorCode;
import com.swaggeraiagent.shared.error.PlatformException;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class HttpRequestFactoryTest {

    private final JsonMapper json = JsonMapper.builder().build();
    private final HttpRequestFactory factory = new HttpRequestFactory(ExecutionTestSupport.properties(Set.of()), json);
    private final ServiceDescriptor service = orderServiceDescriptor("https://orders.internal:8443/api/");

    @Test
    void buildsRequestFromRegisteredBaseUrlWithEncodedParameters() {
        OutboundRequest request = factory.build(executableOrders(), service,
                json.readTree("{\"customerId\":\"C 10/24\",\"status\":\"OPEN\"}"), alice(), "corr-12345678");

        assertThat(request.method()).isEqualTo("GET");
        assertThat(request.uri()).hasToString(
                "https://orders.internal:8443/api/customers/C%2010%2F24/orders?status=OPEN");
        assertThat(request.headers()).containsEntry("Authorization", "Bearer token-alice")
                .containsEntry("X-Tenant-Id", "acme")
                .containsEntry("X-Correlation-Id", "corr-12345678");
    }

    @Test
    void pathTraversalAndOriginChangesAreImpossible() {
        assertThatThrownBy(() -> factory.build(executableOrders(), service,
                json.readTree("{\"customerId\":\"..\"}"), alice(), null))
                .isInstanceOf(PlatformException.class);

        OutboundRequest encoded = factory.build(executableOrders(), service,
                json.readTree("{\"customerId\":\"../../admin?x=1#\"}"), alice(), null);
        assertThat(encoded.uri().getHost()).isEqualTo("orders.internal");
        assertThat(encoded.uri().getRawPath()).startsWith("/api/customers/").doesNotContain("/../");

        OutboundRequest hostInjection = factory.build(executableOrders(), service,
                json.readTree("{\"customerId\":\"@evil.example\"}"), alice(), null);
        assertThat(hostInjection.uri().getHost()).isEqualTo("orders.internal");
    }

    @Test
    void enforcesTheGlobalHostAllowlist() {
        HttpRequestFactory strict = new HttpRequestFactory(ExecutionTestSupport.properties(Set.of("other.internal")),
                json);
        assertThatThrownBy(() -> strict.build(executableOrders(), service, json.readTree("{\"customerId\":\"1\"}"),
                alice(), null))
                .extracting(e -> ((PlatformException) e).code()).isEqualTo(ErrorCode.DESTINATION_NOT_ALLOWED);
    }

    @Test
    void rejectsReservedHeadersAndHeaderInjection() {
        ExecutableCapability withHeader = capabilityWith(new OperationContract("GET", "/items", List.of(
                new ParameterSpec("Authorization", ParameterLocation.HEADER, false, "", "{\"type\":\"string\"}"),
                new ParameterSpec("X-Region", ParameterLocation.HEADER, false, "", "{\"type\":\"string\"}")),
                null, false, null, List.of()));

        assertThatThrownBy(() -> factory.build(withHeader, service,
                json.readTree("{\"Authorization\":\"Bearer stolen\"}"), alice(), null))
                .extracting(e -> ((PlatformException) e).code()).isEqualTo(ErrorCode.POLICY_DENIED);
        assertThatThrownBy(() -> factory.build(withHeader, service,
                json.readTree("{\"X-Region\":\"eu\\r\\nX-Admin: true\"}"), alice(), null))
                .isInstanceOf(PlatformException.class);
        assertThat(factory.build(withHeader, service, json.readTree("{\"X-Region\":\"eu\"}"), alice(), null)
                .headers()).containsEntry("X-Region", "eu");
    }

    @Test
    void serializesArraysAsRepeatedQueryParametersAndJsonBodies() {
        ExecutableCapability search = capabilityWith(new OperationContract("POST", "/search", List.of(
                new ParameterSpec("tag", ParameterLocation.QUERY, false, "", "{\"type\":\"array\"}")),
                "{\"type\":\"object\"}", true, null, List.of()));

        OutboundRequest request = factory.build(search, service,
                json.readTree("{\"tag\":[\"a b\",\"c\"],\"body\":{\"q\":\"x\"}}"), alice(), null);

        assertThat(request.uri().getRawQuery()).isEqualTo("tag=a%20b&tag=c");
        assertThat(request.jsonBody()).isEqualTo("{\"q\":\"x\"}");
        assertThat(request.headers()).containsEntry("Content-Type", "application/json");
    }

    @Test
    void doesNotRelayTokensWhenTheServiceUsesNoCredentials() {
        ServiceDescriptor open = new ServiceDescriptor(service.id(), service.displayName(), service.baseUrl(),
                service.specPath(), service.domain(), CredentialMode.NONE, true, service.createdAt(),
                service.updatedAt());
        OutboundRequest request = factory.build(executableOrders(), open, json.readTree("{\"customerId\":\"1\"}"),
                alice(), null);
        assertThat(request.headers()).doesNotContainKey("Authorization");
        assertThat(request.toString()).doesNotContain("token");
    }

    @Test
    void rejectsObjectValuesForScalarParameters() {
        assertThatThrownBy(() -> factory.build(executableOrders(), service,
                json.readTree("{\"customerId\":{\"nested\":true}}"), alice(), null))
                .isInstanceOf(PlatformException.class);
    }

    private static ExecutableCapability capabilityWith(OperationContract contract) {
        ExecutableCapability base = executableOrders();
        return new ExecutableCapability(base.ref(), base.serviceId(), base.domain(), base.risk(), base.summary(),
                base.description(), contract);
    }
}
