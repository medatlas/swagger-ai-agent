package com.swaggeraiagent.execution.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swaggeraiagent.ingestion.application.OpenApiNormalizer;
import com.swaggeraiagent.ingestion.application.ParsedSpec;
import com.swaggeraiagent.registry.api.ExecutableCapability;
import com.swaggeraiagent.registry.api.NormalizedOperation;
import com.swaggeraiagent.shared.domain.CapabilityId;
import com.swaggeraiagent.shared.domain.CapabilityRef;
import com.swaggeraiagent.shared.domain.RiskLevel;
import com.swaggeraiagent.shared.domain.ServiceId;
import com.swaggeraiagent.shared.error.ErrorCode;
import com.swaggeraiagent.shared.error.PlatformException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * Contract test against real Springdoc 3.x output captured from {@code sample-services/commerce-demo}: the
 * documents in {@code src/test/resources/openapi} must normalize, and the resulting contracts must validate real
 * payloads end to end (arguments in, response out, redaction).
 */
class SpringdocContractTest {

    private final JsonMapper json = JsonMapper.builder().build();
    private final OpenApiNormalizer normalizer = new OpenApiNormalizer();
    private final ArgumentValidator validator = new ArgumentValidator(new ToolInputSchemaFactory(json), json);
    private final ResponseProcessor responses = new ResponseProcessor(validator, new ExecutionProperties(
            null, null, null, 12000, Set.of(), Set.of("dateofbirth"), 3, null, "X-Tenant-Id"), json);

    @Test
    void normalizesEveryOperationOfAllThreeServices() throws IOException {
        assertThat(operations("customers").keySet())
                .containsExactlyInAnyOrder("searchCustomers", "getCustomer", "getCustomerOrders");
        assertThat(operations("orders").keySet())
                .containsExactlyInAnyOrder("getOrder", "checkCancellationEligibility", "cancelOrder");
        assertThat(operations("shipping").keySet())
                .containsExactlyInAnyOrder("findShipmentsByOrder", "getShipmentStatus");
    }

    @Test
    void readsRiskHintsAndKeepsResponseSchemasFromWildcardMediaTypes() throws IOException {
        Map<String, NormalizedOperation> orders = operations("orders");
        assertThat(orders.get("cancelOrder").suggestedRisk()).isEqualTo(RiskLevel.BUSINESS_CRITICAL_WRITE);
        assertThat(orders.get("getOrder").suggestedRisk()).isEqualTo(RiskLevel.READ_ONLY);
        // Springdoc declares responses as */*; the schema must still be captured so responses are validated.
        assertThat(orders.get("getOrder").contract().responseSchemaJson()).contains("orderId");
        assertThat(orders.get("cancelOrder").contract().requestBodyRequired()).isTrue();
    }

    @Test
    void validatesArgumentsAgainstParameterPatterns() throws IOException {
        ExecutableCapability getCustomer = executable("customer-service", operations("customers").get("getCustomer"));

        assertThat(validator.validateArguments(getCustomer, "{\"customerId\":\"C-1001\"}").get("customerId")
                .asString()).isEqualTo("C-1001");
        assertThatThrownBy(() -> validator.validateArguments(getCustomer, "{\"customerId\":\"../admin\"}"))
                .isInstanceOf(PlatformException.class)
                .extracting(e -> ((PlatformException) e).code()).isEqualTo(ErrorCode.VALIDATION_FAILED);
    }

    @Test
    void acceptsRealResponsesAndRedactsPersonalData() throws IOException {
        ExecutableCapability getCustomer = executable("customer-service", operations("customers").get("getCustomer"));
        String body = """
                {"customerId":"C-1001","name":"Jane Cooper","email":"jane.cooper@example.com","city":"Chicago",
                 "tier":"GOLD","dateOfBirth":"1986-04-12"}""";

        String output = responses.process(getCustomer, new HttpResult(200, "application/json",
                body.getBytes(StandardCharsets.UTF_8)));

        assertThat(output).contains("\"tier\":\"GOLD\"").contains("\"dateOfBirth\":\"[REDACTED]\"")
                .doesNotContain("1986");
    }

    @Test
    void rejectsResponsesThatViolateTheRegisteredSchema() throws IOException {
        ExecutableCapability getOrder = executable("order-service", operations("orders").get("getOrder"));
        String body = "{\"orderId\":\"O-5001\",\"status\":\"TELEPORTED\"}";

        assertThatThrownBy(() -> responses.process(getOrder, new HttpResult(200, "application/json",
                body.getBytes(StandardCharsets.UTF_8))))
                .isInstanceOf(PlatformException.class)
                .extracting(e -> ((PlatformException) e).code()).isEqualTo(ErrorCode.MALFORMED_RESPONSE);
    }

    private Map<String, NormalizedOperation> operations(String group) throws IOException {
        try (InputStream in = getClass().getResourceAsStream("/openapi/commerce-demo-" + group + ".json")) {
            assertThat(in).as("fixture for %s", group).isNotNull();
            ParsedSpec spec = normalizer.normalize(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            assertThat(spec.warnings()).isEmpty();
            return spec.operations().stream()
                    .collect(Collectors.toMap(NormalizedOperation::operationId, Function.identity()));
        }
    }

    private static ExecutableCapability executable(String service, NormalizedOperation op) {
        ServiceId serviceId = new ServiceId(service);
        return new ExecutableCapability(new CapabilityRef(CapabilityId.of(serviceId, op.operationId()), 1), serviceId,
                "demo", op.suggestedRisk(), op.summary(), op.description(), op.contract());
    }
}
