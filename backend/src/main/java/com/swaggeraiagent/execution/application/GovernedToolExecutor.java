package com.swaggeraiagent.execution.application;

import com.swaggeraiagent.discovery.api.ServiceCatalog;
import com.swaggeraiagent.discovery.api.ServiceDescriptor;
import com.swaggeraiagent.execution.api.ToolExecutor;
import com.swaggeraiagent.execution.api.ToolInvocation;
import com.swaggeraiagent.execution.api.ToolResult;
import com.swaggeraiagent.governance.api.AuditEvent;
import com.swaggeraiagent.governance.api.AuditRecorder;
import com.swaggeraiagent.governance.api.PolicyDecision;
import com.swaggeraiagent.governance.api.PolicyDecisionPoint;
import com.swaggeraiagent.governance.api.QuotaGuard;
import com.swaggeraiagent.registry.api.CapabilityRegistry;
import com.swaggeraiagent.registry.api.ExecutableCapability;
import com.swaggeraiagent.shared.domain.ServiceId;
import com.swaggeraiagent.shared.error.ErrorCode;
import com.swaggeraiagent.shared.error.PlatformException;
import java.util.HashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

/**
 * Executes one capability version, failing closed at every step. Order matters: cheap, deterministic checks run
 * before any network call, and nothing from the model is trusted beyond the validated argument object.
 */
@Service
class GovernedToolExecutor implements ToolExecutor {

    private static final Logger log = LoggerFactory.getLogger(GovernedToolExecutor.class);

    private final CapabilityRegistry registry;
    private final ServiceCatalog catalog;
    private final PolicyDecisionPoint policy;
    private final QuotaGuard quotas;
    private final ArgumentValidator validator;
    private final HttpRequestFactory requests;
    private final HttpInvoker http;
    private final ResponseProcessor responses;
    private final ServiceHealthTracker health;
    private final AuditRecorder audit;

    GovernedToolExecutor(CapabilityRegistry registry, ServiceCatalog catalog, PolicyDecisionPoint policy,
                         QuotaGuard quotas, ArgumentValidator validator, HttpRequestFactory requests,
                         HttpInvoker http, ResponseProcessor responses, ServiceHealthTracker health,
                         AuditRecorder audit) {
        this.registry = registry;
        this.catalog = catalog;
        this.policy = policy;
        this.quotas = quotas;
        this.validator = validator;
        this.requests = requests;
        this.http = http;
        this.responses = responses;
        this.health = health;
        this.audit = audit;
    }

    @Override
    public ToolResult execute(ToolInvocation invocation) {
        long started = System.nanoTime();
        int status = 0;
        ServiceId serviceId = invocation.ref().id().serviceId();
        try {
            ExecutableCapability capability = registry.resolveExecutable(invocation.ref());
            PolicyDecision decision = policy.decideExecution(invocation.caller(), capability.ref().id(),
                    capability.domain(), capability.risk());
            if (!decision.allowed()) {
                throw new PlatformException(ErrorCode.POLICY_DENIED, decision.reason());
            }
            ServiceDescriptor service = catalog.find(serviceId)
                    .filter(ServiceDescriptor::enabled)
                    .orElseThrow(() -> new PlatformException(ErrorCode.SERVICE_UNAVAILABLE,
                            "Service '" + serviceId + "' is not enabled"));
            if (!health.isAvailable(serviceId)) {
                throw new PlatformException(ErrorCode.SERVICE_UNAVAILABLE,
                        "Service '" + serviceId + "' is temporarily unavailable");
            }
            JsonNode arguments = validator.validateArguments(capability, invocation.argumentsJson());
            quotas.acquire(invocation.caller(), serviceId);
            OutboundRequest request = requests.build(capability, service, arguments, invocation.caller(),
                    invocation.correlationId());

            HttpResult result = invokeTracked(serviceId, request);
            status = result.status();
            if (status < 200 || status >= 300) {
                throw new PlatformException(ErrorCode.UPSTREAM_FAILURE, describeStatus(status));
            }
            String output = responses.process(capability, result);
            ToolResult success = ToolResult.success(invocation.ref(), status, output, elapsedMs(started));
            auditAttempt(invocation, success);
            return success;
        } catch (PlatformException e) {
            ToolResult failure = ToolResult.failure(invocation.ref(), status, e.code(), e.getMessage(),
                    elapsedMs(started));
            auditAttempt(invocation, failure);
            return failure;
        } catch (RuntimeException e) {
            log.error("Unexpected failure executing {}", invocation.ref(), e);
            ToolResult failure = ToolResult.failure(invocation.ref(), status, ErrorCode.INTERNAL_ERROR,
                    "Unexpected execution failure", elapsedMs(started));
            auditAttempt(invocation, failure);
            return failure;
        }
    }

    private HttpResult invokeTracked(ServiceId serviceId, OutboundRequest request) {
        try {
            HttpResult result = http.invoke(request);
            if (result.status() >= 500) {
                health.recordFailure(serviceId);
            } else {
                health.recordSuccess(serviceId);
            }
            return result;
        } catch (PlatformException e) {
            if (e.code() == ErrorCode.UPSTREAM_TIMEOUT || e.code() == ErrorCode.UPSTREAM_FAILURE) {
                health.recordFailure(serviceId);
            }
            throw e;
        }
    }

    private static String describeStatus(int status) {
        return switch (status) {
            case 400, 422 -> "Service rejected the request as invalid (HTTP " + status + ")";
            case 401, 403 -> "Service denied access for this user (HTTP " + status + ")";
            case 404 -> "Service found no matching resource (HTTP 404)";
            case 409 -> "Service reported a conflict (HTTP 409)";
            case 429 -> "Service is rate limiting requests (HTTP 429)";
            default -> "Service call failed (HTTP " + status + ")";
        };
    }

    private void auditAttempt(ToolInvocation invocation, ToolResult result) {
        Map<String, Object> detail = new HashMap<>();
        detail.put("httpStatus", result.httpStatus());
        detail.put("durationMs", result.durationMs());
        if (!result.success()) {
            detail.put("errorCode", result.errorCode().name());
        }
        audit.record(new AuditEvent("TOOL_EXECUTION", invocation.caller().subject(), invocation.caller().tenant(),
                invocation.correlationId(), invocation.ref().id().value(), invocation.ref().version(),
                result.success() ? "SUCCESS" : "FAILURE", detail));
    }

    private static long elapsedMs(long startedNanos) {
        return (System.nanoTime() - startedNanos) / 1_000_000;
    }
}
