package com.swaggeraiagent.support;

import com.swaggeraiagent.discovery.api.CredentialMode;
import com.swaggeraiagent.discovery.api.ServiceDescriptor;
import com.swaggeraiagent.registry.api.ExecutableCapability;
import com.swaggeraiagent.registry.api.NormalizedOperation;
import com.swaggeraiagent.registry.api.OperationContract;
import com.swaggeraiagent.registry.api.ParameterLocation;
import com.swaggeraiagent.registry.api.ParameterSpec;
import com.swaggeraiagent.shared.domain.CapabilityId;
import com.swaggeraiagent.shared.domain.CapabilityRef;
import com.swaggeraiagent.shared.domain.Caller;
import com.swaggeraiagent.shared.domain.RiskLevel;
import com.swaggeraiagent.shared.domain.ServiceId;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

/** Shared test data. */
public final class Fixtures {

    public static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");
    public static final ServiceId ORDER_SERVICE = ServiceId.of("order-service");
    public static final CapabilityId GET_ORDERS = CapabilityId.of(ORDER_SERVICE, "getCustomerOrders");

    private Fixtures() {
    }

    public static Clock clock() {
        return Clock.fixed(NOW, ZoneOffset.UTC);
    }

    public static Caller alice() {
        return new Caller("alice", "acme", Set.of("agent-user"), "token-alice");
    }

    public static OperationContract ordersContract() {
        return new OperationContract("GET", "/customers/{customerId}/orders", List.of(
                new ParameterSpec("customerId", ParameterLocation.PATH, true, "Customer id", "{\"type\":\"string\"}"),
                new ParameterSpec("status", ParameterLocation.QUERY, false, "",
                        "{\"type\":\"string\",\"enum\":[\"OPEN\",\"SHIPPED\"]}")),
                null, false, "{\"type\":\"array\",\"items\":{\"type\":\"object\"}}", List.of("bearer"));
    }

    public static NormalizedOperation operation(String operationId, String contractHash, String semanticHash,
                                                boolean deprecated) {
        return new NormalizedOperation(operationId, "Retrieve customer orders", "Find orders by customer",
                List.of("orders"), deprecated, RiskLevel.READ_ONLY, ordersContract(), contractHash, semanticHash);
    }

    public static ExecutableCapability executableOrders() {
        return new ExecutableCapability(new CapabilityRef(GET_ORDERS, 1), ORDER_SERVICE, "order-management",
                RiskLevel.READ_ONLY, "Retrieve customer orders", "Find orders by customer", ordersContract());
    }

    public static ServiceDescriptor orderServiceDescriptor(String baseUrl) {
        return new ServiceDescriptor(ORDER_SERVICE, "Order Service", URI.create(baseUrl), "/v3/api-docs",
                "order-management", CredentialMode.RELAY_USER_TOKEN, true, NOW, NOW);
    }
}
