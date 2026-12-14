package com.swaggeraiagent.execution.api;

import com.swaggeraiagent.shared.domain.CapabilityRef;
import com.swaggeraiagent.shared.error.ErrorCode;

/**
 * Normalized execution outcome.
 *
 * @param output     redacted, size-limited JSON safe to pass to the model; {@code null} on failure
 * @param httpStatus downstream status, or 0 when no request was sent
 */
public record ToolResult(
        CapabilityRef ref,
        boolean success,
        int httpStatus,
        String output,
        ErrorCode errorCode,
        String errorMessage,
        long durationMs) {

    public static ToolResult success(CapabilityRef ref, int status, String output, long durationMs) {
        return new ToolResult(ref, true, status, output, null, null, durationMs);
    }

    public static ToolResult failure(CapabilityRef ref, int status, ErrorCode code, String message, long durationMs) {
        return new ToolResult(ref, false, status, null, code, message, durationMs);
    }
}
