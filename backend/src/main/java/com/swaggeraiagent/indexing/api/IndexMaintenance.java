package com.swaggeraiagent.indexing.api;

/** Published maintenance API. */
public interface IndexMaintenance {

    /** Processes pending outbox entries; returns the number processed successfully. */
    int synchronizePending();

    /** Drops and rebuilds the index from the registry; returns the number of indexed documents. */
    int rebuild();
}
