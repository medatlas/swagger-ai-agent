package com.swaggeraiagent.demo.support;

/** A resource does not exist for the caller's tenant. Cross-tenant lookups are reported the same way. */
public class NotFoundException extends RuntimeException {

    public NotFoundException(String message) {
        super(message);
    }
}
