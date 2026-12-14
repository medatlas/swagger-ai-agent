package com.swaggeraiagent.demo.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record Order(String orderId, String customerId, OrderStatus status, Instant placedAt, BigDecimal total,
                    String currency, List<OrderLine> lines) {

    public Order {
        lines = List.copyOf(lines);
    }

    public CancellationEligibility cancellationEligibility() {
        return status.isCancellable()
                ? new CancellationEligibility(orderId, true, "Order has not left the warehouse yet.")
                : new CancellationEligibility(orderId, false, "Order is " + status + " and can no longer be cancelled.");
    }

    public Order cancel() {
        if (!status.isCancellable()) {
            throw new IllegalStateException("Order " + orderId + " is " + status + " and cannot be cancelled");
        }
        return new Order(orderId, customerId, OrderStatus.CANCELLED, placedAt, total, currency, lines);
    }
}
