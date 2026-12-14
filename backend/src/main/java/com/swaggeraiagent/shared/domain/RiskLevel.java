package com.swaggeraiagent.shared.domain;

import java.util.Arrays;

/** Business-semantic risk classification (IMPLEMENTATION_PLAN.md section 4). HTTP methods are only hints. */
public enum RiskLevel {
    READ_ONLY(1),
    LOW_RISK_WRITE(2),
    BUSINESS_CRITICAL_WRITE(3),
    RESTRICTED(4);

    private final int level;

    RiskLevel(int level) {
        this.level = level;
    }

    public int level() {
        return level;
    }

    public boolean isAtMost(RiskLevel other) {
        return level <= other.level;
    }

    public static RiskLevel fromLevel(int level) {
        return Arrays.stream(values())
                .filter(r -> r.level == level)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown risk level " + level));
    }

    public static RiskLevel max(RiskLevel a, RiskLevel b) {
        return a.level >= b.level ? a : b;
    }
}
