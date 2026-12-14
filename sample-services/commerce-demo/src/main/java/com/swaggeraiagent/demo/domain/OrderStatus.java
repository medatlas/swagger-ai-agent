package com.swaggeraiagent.demo.domain;

public enum OrderStatus {
    PLACED, PACKED, SHIPPED, DELIVERED, CANCELLED;

    /** Orders can be cancelled until they leave the warehouse. */
    public boolean isCancellable() {
        return this == PLACED || this == PACKED;
    }
}
