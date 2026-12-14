package com.swaggeraiagent.demo.domain;

import java.time.Instant;
import java.time.LocalDate;

public record Shipment(String shipmentId, String orderId, String carrier, ShipmentStatus status,
                       String lastLocation, LocalDate estimatedDelivery, Instant updatedAt) {
}
