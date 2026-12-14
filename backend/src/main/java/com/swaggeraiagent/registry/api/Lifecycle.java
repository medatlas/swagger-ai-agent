package com.swaggeraiagent.registry.api;

/** Contract lifecycle as observed in the source OpenAPI document. Only ACTIVE capabilities can execute. */
public enum Lifecycle {
    ACTIVE,
    DEPRECATED,
    REMOVED
}
