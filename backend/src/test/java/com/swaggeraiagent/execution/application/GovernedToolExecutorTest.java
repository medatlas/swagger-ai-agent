package com.swaggeraiagent.execution.application;

import static com.swaggeraiagent.support.Fixtures.ORDER_SERVICE;
import static com.swaggeraiagent.support.Fixtures.alice;
import static com.swaggeraiagent.support.Fixtures.executableOrders;
import static com.swaggeraiagent.support.Fixtures.orderServiceDescriptor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.swaggeraiagent.discovery.api.ServiceCatalog;
import com.swaggeraiagent.execution.api.ToolInvocation;
import com.swaggeraiagent.execution.api.ToolResult;
import com.swaggeraiagent.governance.api.PolicyDecision;
import com.swaggeraiagent.governance.api.PolicyDecisionPoint;
import com.swaggeraiagent.governance.api.QuotaGuard;
import com.swaggeraiagent.registry.api.CapabilityRegistry;
import com.swaggeraiagent.shared.domain.CapabilityRef;
import com.swaggeraiagent.shared.error.ErrorCode;
import com.swaggeraiagent.shared.error.PlatformException;
import com.swaggeraiagent.support.Fixtures;
import com.swaggeraiagent.support.RecordingAudit;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class GovernedToolExecutorTest {

    private final JsonMapper json = JsonMapper.builder().build();
    private final CapabilityRegistry registry = mock(CapabilityRegistry.class);
    private final ServiceCatalog catalog = mock(ServiceCatalog.class);
    private final PolicyDecisionPoint policy = mock(PolicyDecisionPoint.class);
    private final QuotaGuard quotas = mock(QuotaGuard.class);
    private final HttpInvoker http = mock(HttpInvoker.class);
    private final RecordingAudit audit = new RecordingAudit();
    private final ExecutionProperties properties = ExecutionTestSupport.properties(Set.of());
    private final ServiceHealthTracker health = new ServiceHealthTracker(properties, Fixtures.clock());
    private GovernedToolExecutor executor;
    private final CapabilityRef ref = executableOrders().ref();

    @BeforeEach
    void setUp() {
        ToolInputSchemaFactory schemas = new ToolInputSchemaFactory(json);
        ArgumentValidator validator = new ArgumentValidator(schemas, json);
        executor = new GovernedToolExecutor(registry, catalog, policy, quotas, validator,
                new HttpRequestFactory(properties, json), http, new ResponseProcessor(validator, properties, json),
                health, audit);
        when(registry.resolveExecutable(ref)).thenReturn(executableOrders());
        when(policy.decideExecution(any(), any(), any(), any())).thenReturn(PolicyDecision.allow());
        when(catalog.find(ORDER_SERVICE)).thenReturn(Optional.of(orderServiceDescriptor("http://orders:8080/")));
    }

    @Test
    void executesAndRedactsSensitiveFields() {
        respond(200, "[{\"orderId\":\"O1\",\"customer\":{\"ssn\":\"123\",\"name\":\"John\"},\"access_token\":\"t\"}]");

        ToolResult result = execute("{\"customerId\":\"C1\"}");

        assertThat(result.success()).isTrue();
        assertThat(result.output()).contains("O1").contains("John").doesNotContain("123")
                .contains("\"ssn\":\"[REDACTED]\"").contains("\"access_token\":\"[REDACTED]\"");
        assertThat(audit.events).singleElement().satisfies(e -> {
            assertThat(e.type()).isEqualTo("TOOL_EXECUTION");
            assertThat(e.outcome()).isEqualTo("SUCCESS");
            assertThat(e.detail().toString()).doesNotContain("John");
        });
    }

    @Test
    void invalidArgumentsFailBeforeAnyNetworkCall() {
        ToolResult missing = execute("{}");
        ToolResult wrongEnum = execute("{\"customerId\":\"C1\",\"status\":\"LOST\"}");
        ToolResult unknownField = execute("{\"customerId\":\"C1\",\"url\":\"http://evil\"}");
        ToolResult notJson = execute("not json");

        assertThat(missing.errorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
        assertThat(wrongEnum.errorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
        assertThat(unknownField.errorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
        assertThat(notJson.errorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
        verify(http, never()).invoke(any());
    }

    @Test
    void staleOrUnapprovedVersionsFailClosed() {
        when(registry.resolveExecutable(ref)).thenThrow(new PlatformException(ErrorCode.STALE_CAPABILITY, "stale"));

        assertThat(execute("{\"customerId\":\"C1\"}").errorCode()).isEqualTo(ErrorCode.STALE_CAPABILITY);
        verify(http, never()).invoke(any());
    }

    @Test
    void policyDenialAndQuotaExhaustionStopExecution() {
        when(policy.decideExecution(any(), any(), any(), any())).thenReturn(PolicyDecision.deny("writes disabled"));
        assertThat(execute("{\"customerId\":\"C1\"}").errorCode()).isEqualTo(ErrorCode.POLICY_DENIED);

        when(policy.decideExecution(any(), any(), any(), any())).thenReturn(PolicyDecision.allow());
        doThrow(new PlatformException(ErrorCode.QUOTA_EXCEEDED, "quota")).when(quotas).acquire(any(), any());
        assertThat(execute("{\"customerId\":\"C1\"}").errorCode()).isEqualTo(ErrorCode.QUOTA_EXCEEDED);
        verify(http, never()).invoke(any());
    }

    @Test
    void disabledServicesAreNotCalled() {
        when(catalog.find(ORDER_SERVICE)).thenReturn(Optional.empty());
        assertThat(execute("{\"customerId\":\"C1\"}").errorCode()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE);
    }

    @Test
    void downstreamErrorsAreNormalizedAndOpenTheCircuit() {
        respond(403, "{\"error\":\"forbidden\"}");
        ToolResult denied = execute("{\"customerId\":\"C1\"}");
        assertThat(denied.errorCode()).isEqualTo(ErrorCode.UPSTREAM_FAILURE);
        assertThat(denied.errorMessage()).contains("denied access").doesNotContain("forbidden\"");
        assertThat(health.isAvailable(ORDER_SERVICE)).isTrue();

        respond(503, "");
        execute("{\"customerId\":\"C1\"}");
        when(http.invoke(any())).thenThrow(new PlatformException(ErrorCode.UPSTREAM_TIMEOUT, "timeout"));
        assertThat(execute("{\"customerId\":\"C1\"}").errorCode()).isEqualTo(ErrorCode.UPSTREAM_TIMEOUT);

        assertThat(health.isAvailable(ORDER_SERVICE)).isFalse();
        assertThat(execute("{\"customerId\":\"C1\"}").errorCode()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE);
    }

    @Test
    void responsesMustMatchTheRegisteredSchema() {
        respond(200, "{\"not\":\"an array\"}");
        assertThat(execute("{\"customerId\":\"C1\"}").errorCode()).isEqualTo(ErrorCode.MALFORMED_RESPONSE);

        respond(200, "<html>oops</html>");
        assertThat(execute("{\"customerId\":\"C1\"}").errorCode()).isEqualTo(ErrorCode.MALFORMED_RESPONSE);
    }

    @Test
    void largeArraysAreTruncatedWithinTheOutputBudget() {
        StringBuilder body = new StringBuilder("[");
        for (int i = 0; i < 50; i++) {
            body.append(i == 0 ? "" : ",").append("{\"orderId\":\"O").append(i).append("\"}");
        }
        respond(200, body.append("]").toString());

        ToolResult result = execute("{\"customerId\":\"C1\"}");

        assertThat(result.success()).isTrue();
        assertThat(result.output().length()).isLessThanOrEqualTo(400);
        assertThat(result.output()).contains("\"truncated\":true").contains("\"totalItems\":50");
    }

    @Test
    void emptyBodiesAreAccepted() {
        respond(204, "");
        assertThat(execute("{\"customerId\":\"C1\"}").output()).isEqualTo("{\"status\":204,\"data\":null}");
    }

    @Test
    void unexpectedFailuresAreContained() {
        when(http.invoke(any())).thenThrow(new IllegalStateException("boom"));
        ToolResult result = execute("{\"customerId\":\"C1\"}");
        assertThat(result.errorCode()).isEqualTo(ErrorCode.INTERNAL_ERROR);
        assertThat(result.errorMessage()).doesNotContain("boom");
    }

    private ToolResult execute(String arguments) {
        return executor.execute(new ToolInvocation(alice(), ref, arguments, "corr-12345678"));
    }

    private void respond(int status, String body) {
        when(http.invoke(any())).thenReturn(new HttpResult(status, "application/json",
                body.getBytes(StandardCharsets.UTF_8)));
    }
}
