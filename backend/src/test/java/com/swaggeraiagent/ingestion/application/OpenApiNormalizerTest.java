package com.swaggeraiagent.ingestion.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swaggeraiagent.registry.api.NormalizedOperation;
import com.swaggeraiagent.registry.api.ParameterLocation;
import com.swaggeraiagent.registry.api.ParameterSpec;
import com.swaggeraiagent.shared.domain.RiskLevel;
import com.swaggeraiagent.shared.error.ErrorCode;
import com.swaggeraiagent.shared.error.PlatformException;
import org.junit.jupiter.api.Test;

class OpenApiNormalizerTest {

    private final OpenApiNormalizer normalizer = new OpenApiNormalizer();

    private static final String SPEC = """
            openapi: 3.0.3
            info: { title: Orders, version: "1" }
            security: [ { bearer: [] } ]
            paths:
              /customers/{customerId}/orders:
                parameters:
                  - $ref: '#/components/parameters/CustomerId'
                get:
                  operationId: getCustomerOrders
                  summary: Retrieve customer orders
                  description: Find orders by customer and status
                  tags: [orders]
                  parameters:
                    - name: status
                      in: query
                      schema: { type: string, enum: [OPEN, SHIPPED], example: OPEN }
                  responses:
                    '200':
                      description: ok
                      content:
                        application/json:
                          schema:
                            type: array
                            items: { $ref: '#/components/schemas/Order' }
              /orders/{orderId}/cancel:
                post:
                  operationId: cancelOrder
                  x-ai-agent: { risk-level: HIGH }
                  parameters:
                    - { name: orderId, in: path, required: true, schema: { type: string } }
                  responses: { '200': { description: ok } }
              /legacy:
                get:
                  summary: no operation id
                  responses: { '200': { description: ok } }
              /cookies:
                get:
                  operationId: cookieOp
                  parameters:
                    - { name: session, in: cookie, schema: { type: string } }
                  responses: { '200': { description: ok } }
            components:
              parameters:
                CustomerId: { name: customerId, in: path, required: true, schema: { type: string } }
              schemas:
                Order:
                  type: object
                  properties:
                    orderId: { type: string, example: O-1 }
                    total: { type: number, minimum: 0, exclusiveMinimum: true }
                    note: { type: string, nullable: true }
                    example: { type: string }
                    parent: { $ref: '#/components/schemas/Order' }
                  x-internal: true
            """;

    @Test
    void normalizesOperationsResolvingReferencesAndMergingPathParameters() {
        ParsedSpec parsed = normalizer.normalize(SPEC);

        assertThat(parsed.title()).isEqualTo("Orders");
        assertThat(parsed.operations()).extracting(NormalizedOperation::operationId)
                .containsExactly("getCustomerOrders", "cancelOrder");
        NormalizedOperation orders = parsed.operations().getFirst();
        assertThat(orders.contract().method()).isEqualTo("GET");
        assertThat(orders.contract().parameters()).extracting(ParameterSpec::name, ParameterSpec::location,
                        ParameterSpec::required)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("customerId", ParameterLocation.PATH, true),
                        org.assertj.core.groups.Tuple.tuple("status", ParameterLocation.QUERY, false));
        assertThat(orders.contract().securitySchemes()).containsExactly("bearer");
        assertThat(orders.suggestedRisk()).isEqualTo(RiskLevel.READ_ONLY);
        assertThat(orders.tags()).containsExactly("orders");
    }

    @Test
    void convertsSchemasToJsonSchemaAndStripsExamplesAndExtensions() {
        String response = normalizer.normalize(SPEC).operations().getFirst().contract().responseSchemaJson();

        assertThat(response).doesNotContain("\"example\":\"O-1\"").doesNotContain("x-internal")
                .doesNotContain("$ref")
                .contains("\"type\":[\"string\",\"null\"]")
                .contains("\"exclusiveMinimum\":0")
                .contains("Recursive reference to Order")
                // a property that happens to be called "example" is data, not a keyword, and is kept
                .contains("\"example\":{\"type\":\"string\"}");
        String statusSchema = normalizer.normalize(SPEC).operations().getFirst().contract().parameters().get(1)
                .schemaJson();
        assertThat(statusSchema).isEqualTo("{\"enum\":[\"OPEN\",\"SHIPPED\"],\"type\":\"string\"}");
    }

    @Test
    void skipsUnsupportedOperationsWithWarnings() {
        ParsedSpec parsed = normalizer.normalize(SPEC);

        assertThat(parsed.warnings()).hasSize(2)
                .anyMatch(w -> w.contains("/legacy") && w.contains("operationId"))
                .anyMatch(w -> w.contains("cookieOp") && w.contains("cookie"));
    }

    @Test
    void writeOperationsAreNeverClassifiedBelowWriteAndHintsOnlyRaiseRisk() {
        NormalizedOperation cancel = normalizer.normalize(SPEC).operations().get(1);
        assertThat(cancel.suggestedRisk()).isEqualTo(RiskLevel.BUSINESS_CRITICAL_WRITE);

        String loweringAttempt = SPEC.replace("x-ai-agent: { risk-level: HIGH }",
                "x-ai-agent: { risk-level: READ_ONLY }");
        assertThat(normalizer.normalize(loweringAttempt).operations().get(1).suggestedRisk())
                .isEqualTo(RiskLevel.BUSINESS_CRITICAL_WRITE);

        String disabled = SPEC.replace("x-ai-agent: { risk-level: HIGH }", "x-ai-agent: { enabled: false }");
        assertThat(normalizer.normalize(disabled).operations().get(1).suggestedRisk())
                .isEqualTo(RiskLevel.RESTRICTED);
    }

    @Test
    void readOperationsCanBeRaisedByHints() {
        String hinted = SPEC.replace("operationId: getCustomerOrders",
                "operationId: getCustomerOrders\n      x-ai-agent: { operation-type: WRITE }");
        assertThat(normalizer.normalize(hinted).operations().getFirst().suggestedRisk())
                .isEqualTo(RiskLevel.LOW_RISK_WRITE);
    }

    @Test
    void contractHashIgnoresDescriptionsButTracksSchemaChanges() {
        NormalizedOperation original = normalizer.normalize(SPEC).operations().getFirst();
        NormalizedOperation reworded = normalizer.normalize(SPEC.replace("Find orders by customer and status",
                "Lists the orders of a customer")).operations().getFirst();
        NormalizedOperation schemaChanged = normalizer.normalize(SPEC.replace("enum: [OPEN, SHIPPED]",
                "enum: [OPEN, SHIPPED, CANCELLED]")).operations().getFirst();

        assertThat(reworded.contractHash()).isEqualTo(original.contractHash());
        assertThat(reworded.semanticHash()).isNotEqualTo(original.semanticHash());
        assertThat(schemaChanged.contractHash()).isNotEqualTo(original.contractHash());
    }

    @Test
    void hashesAreStableAcrossKeyOrderAndFormat() {
        String json = """
                {"paths":{"/a":{"get":{"responses":{"200":{"description":"ok","content":{"application/json":
                {"schema":{"properties":{"b":{"type":"string"},"a":{"type":"integer"}},"type":"object"}}}}},
                "operationId":"getA"}}},"openapi":"3.1.0","info":{"title":"A","version":"1"}}""";
        String yaml = """
                openapi: 3.1.0
                info: { title: A, version: "1" }
                paths:
                  /a:
                    get:
                      operationId: getA
                      responses:
                        '200':
                          description: ok
                          content:
                            application/json:
                              schema: { type: object, properties: { a: { type: integer }, b: { type: string } } }
                """;
        assertThat(normalizer.normalize(json).operations().getFirst().contractHash())
                .isEqualTo(normalizer.normalize(yaml).operations().getFirst().contractHash());
    }

    @Test
    void rejectsDuplicateOperationIds() {
        String duplicate = SPEC.replace("operationId: cancelOrder", "operationId: getCustomerOrders");
        assertThatThrownBy(() -> normalizer.normalize(duplicate))
                .isInstanceOf(PlatformException.class)
                .hasMessageContaining("Duplicate operationId")
                .extracting(e -> ((PlatformException) e).code()).isEqualTo(ErrorCode.SPEC_INVALID);
    }

    @Test
    void rejectsExternalReferencesSoIngestionNeverFetchesArbitraryUrls() {
        String external = SPEC.replace("$ref: '#/components/schemas/Order'",
                "$ref: 'http://evil.example/schema.json'");
        assertThatThrownBy(() -> normalizer.normalize(external))
                .isInstanceOf(PlatformException.class)
                .hasMessageContaining("Only local references");
    }

    @Test
    void rejectsInvalidDocuments() {
        assertThatThrownBy(() -> normalizer.normalize("")).hasMessageContaining("Empty");
        assertThatThrownBy(() -> normalizer.normalize("{not json")).hasMessageContaining("not valid");
        assertThatThrownBy(() -> normalizer.normalize("swagger: '2.0'\npaths: {}"))
                .hasMessageContaining("OpenAPI 3.x");
        assertThatThrownBy(() -> normalizer.normalize("openapi: 3.0.0\ninfo: {}"))
                .hasMessageContaining("paths");
        assertThatThrownBy(() -> normalizer.normalize(SPEC.replace("'#/components/parameters/CustomerId'",
                "'#/components/parameters/Missing'"))).hasMessageContaining("Unresolvable");
    }

    @Test
    void requestBodiesMustBeJson() {
        String spec = """
                openapi: 3.0.0
                info: { title: X, version: "1" }
                paths:
                  /upload:
                    post:
                      operationId: upload
                      requestBody:
                        content: { multipart/form-data: { schema: { type: object } } }
                      responses: { '204': { description: done } }
                  /orders:
                    post:
                      operationId: createOrder
                      requestBody:
                        required: true
                        content: { application/json: { schema: { type: object, required: [sku] } } }
                      responses: { '201': { description: created } }
                """;
        ParsedSpec parsed = normalizer.normalize(spec);
        assertThat(parsed.operations()).extracting(NormalizedOperation::operationId).containsExactly("createOrder");
        assertThat(parsed.operations().getFirst().contract().requestBodyRequired()).isTrue();
        assertThat(parsed.operations().getFirst().contract().requestBodySchemaJson()).contains("sku");
        assertThat(parsed.warnings()).anyMatch(w -> w.contains("upload"));
    }
}
