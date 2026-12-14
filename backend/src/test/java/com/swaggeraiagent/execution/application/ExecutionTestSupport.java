package com.swaggeraiagent.execution.application;

import java.time.Duration;
import java.util.Set;
import org.springframework.util.unit.DataSize;

final class ExecutionTestSupport {

    private ExecutionTestSupport() {
    }

    static ExecutionProperties properties(Set<String> allowedHosts) {
        return new ExecutionProperties(Duration.ofSeconds(1), Duration.ofSeconds(2), DataSize.ofKilobytes(64), 400,
                allowedHosts, Set.of("password", "ssn", "accesstoken"), 2, Duration.ofSeconds(30), "X-Tenant-Id");
    }
}
