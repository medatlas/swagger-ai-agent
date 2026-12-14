package com.swaggeraiagent.shared.error;

import java.util.Objects;

/**
 * Expected, classified failure. Messages must be safe to show to an authenticated user: no secrets, tokens or raw
 * downstream payloads.
 */
public class PlatformException extends RuntimeException {

    private final ErrorCode code;

    public PlatformException(ErrorCode code, String message) {
        super(message);
        this.code = Objects.requireNonNull(code);
    }

    public PlatformException(ErrorCode code, String message, Throwable cause) {
        super(message, cause);
        this.code = Objects.requireNonNull(code);
    }

    public ErrorCode code() {
        return code;
    }

    public static PlatformException notFound(String what) {
        return new PlatformException(ErrorCode.NOT_FOUND, what + " not found");
    }

    public static PlatformException validation(String message) {
        return new PlatformException(ErrorCode.VALIDATION_FAILED, message);
    }
}
