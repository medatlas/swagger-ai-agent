package com.swaggeraiagent.orchestration.api;

/** Receives progress updates during a chat turn (for example to stream them as Server-Sent Events). */
@FunctionalInterface
public interface ProgressListener {

    ProgressListener NONE = event -> { };

    void onProgress(ProgressEvent event);
}
