package com.swaggeraiagent.governance.api;

/** Published port for writing audit events. */
public interface AuditRecorder {

    void record(AuditEvent event);
}
