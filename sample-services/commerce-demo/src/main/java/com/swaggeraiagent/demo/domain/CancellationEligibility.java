package com.swaggeraiagent.demo.domain;

public record CancellationEligibility(String orderId, boolean eligible, String reason) {
}
