package com.swaggeraiagent.execution.application;

/** Raw downstream response, already size-limited by the invoker. */
public record HttpResult(int status, String contentType, byte[] body) {
}
