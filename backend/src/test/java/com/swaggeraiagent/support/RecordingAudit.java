package com.swaggeraiagent.support;

import com.swaggeraiagent.governance.api.AuditEvent;
import com.swaggeraiagent.governance.api.AuditRecorder;
import java.util.ArrayList;
import java.util.List;

/** Audit recorder that keeps events in memory for assertions. */
public final class RecordingAudit implements AuditRecorder {

    public final List<AuditEvent> events = new ArrayList<>();

    @Override
    public void record(AuditEvent event) {
        events.add(event);
    }
}
