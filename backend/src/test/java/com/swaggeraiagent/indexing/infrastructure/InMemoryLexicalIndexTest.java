package com.swaggeraiagent.indexing.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.swaggeraiagent.indexing.api.IndexHit;
import com.swaggeraiagent.indexing.application.SemanticDocument;
import com.swaggeraiagent.shared.domain.CapabilityId;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class InMemoryLexicalIndexTest {

    private final InMemoryLexicalIndex index = new InMemoryLexicalIndex();

    @Test
    void ranksByRelevanceAndFiltersByDomain() {
        index.upsert(doc("order-service.getCustomerOrders", "order-management",
                "Operation: get customer orders. Retrieve customer orders filtered by status"));
        index.upsert(doc("shipping-service.getShipmentStatus", "shipping",
                "Operation: get shipment status. Track the shipment of an order"));
        index.upsert(doc("customer-service.searchCustomers", "customer-management",
                "Operation: search customers. Find customers by name"));

        List<IndexHit> hits = index.search("Which orders does the customer have?",
                Set.of("order-management", "customer-management", "shipping"), 3);
        assertThat(hits.getFirst().id().value()).isEqualTo("order-service.getCustomerOrders");

        List<IndexHit> shippingOnly = index.search("shipment status", Set.of("shipping"), 3);
        assertThat(shippingOnly).extracting(h -> h.id().value()).containsExactly("shipping-service.getShipmentStatus");
        assertThat(index.search("orders", Set.of("billing"), 3)).isEmpty();
    }

    @Test
    void supportsDeleteAndClear() {
        index.upsert(doc("order-service.getOrder", "order-management", "get order"));
        index.delete(new CapabilityId("order-service.getOrder"));
        assertThat(index.search("order", Set.of("order-management"), 3)).isEmpty();

        index.upsert(doc("order-service.getOrder", "order-management", "get order"));
        index.clear();
        assertThat(index.search("order", Set.of("order-management"), 3)).isEmpty();
    }

    @Test
    void tokenizesCamelCaseAndPlurals() {
        assertThat(InMemoryLexicalIndex.tokenize("getCustomerOrders for the deliveries"))
                .containsExactly("customer", "order", "delivery");
    }

    private static SemanticDocument doc(String id, String domain, String text) {
        return new SemanticDocument(new CapabilityId(id), 1, domain, id.substring(0, id.indexOf('.')), text);
    }
}
