package com.swaggeraiagent.ingestion.api;

/** Outcome of an ingestion run. */
public enum IngestionStatus {
    /** The specification was processed and reconciled (the diff may be empty). */
    SUCCEEDED,
    /** The specification bytes were identical to the last successful run; nothing was reconciled. */
    UNCHANGED,
    /** The specification could not be fetched or was invalid; the registry was left untouched. */
    FAILED
}
