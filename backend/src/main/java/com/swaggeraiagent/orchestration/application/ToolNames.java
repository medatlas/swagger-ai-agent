package com.swaggeraiagent.orchestration.application;

import com.swaggeraiagent.shared.domain.CapabilityId;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Maps capability IDs to provider-safe tool names ({@code ^[a-zA-Z0-9_-]{1,64}$}). */
final class ToolNames {

    private static final int MAX_LENGTH = 64;

    private ToolNames() {
    }

    static String of(CapabilityId id) {
        String name = id.value().replaceAll("[^A-Za-z0-9_-]", "_");
        if (name.length() <= MAX_LENGTH) {
            return name;
        }
        String suffix = UUID.nameUUIDFromBytes(id.value().getBytes(StandardCharsets.UTF_8)).toString()
                .substring(0, 8);
        return name.substring(0, MAX_LENGTH - 9) + "_" + suffix;
    }
}
