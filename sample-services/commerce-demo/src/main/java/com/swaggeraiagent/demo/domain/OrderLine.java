package com.swaggeraiagent.demo.domain;

import java.math.BigDecimal;

public record OrderLine(String sku, String description, int quantity, BigDecimal unitPrice) {
}
