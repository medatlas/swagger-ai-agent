package com.swaggeraiagent.registry.domain;

/** Classification of an ingested operation relative to the registry (IMPLEMENTATION_PLAN.md section 4.1). */
public enum ChangeKind {
    UNCHANGED,
    /** Summary, description, tags, domain or deprecation changed; contract version unchanged, re-embed only. */
    METADATA_CHANGED,
    /** Contract changed: a new version is created and requires approval. */
    CONTRACT_CHANGED,
    /** Operation re-appeared after removal with the same contract; requires approval again. */
    REACTIVATED
}
