package com.swaggeraiagent.indexing.application;

import com.swaggeraiagent.indexing.api.IndexHit;
import com.swaggeraiagent.shared.domain.CapabilityId;
import java.util.List;
import java.util.Set;

/** Outbound port to a vector (or lexical) search backend. */
public interface VectorIndexPort {

    void upsert(SemanticDocument document);

    void delete(CapabilityId id);

    List<IndexHit> search(String query, Set<String> domains, int topK);

    void clear();
}
