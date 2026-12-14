package com.swaggeraiagent.demo.domain;

import java.time.LocalDate;

/**
 * @param dateOfBirth personal data: returned by the service, redacted by the agent before the model sees it
 */
public record Customer(String customerId, String name, String email, String city, CustomerTier tier,
                       LocalDate dateOfBirth) {
}
