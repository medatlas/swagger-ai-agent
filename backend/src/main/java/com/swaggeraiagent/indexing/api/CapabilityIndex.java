package com.swaggeraiagent.indexing.api;

import java.util.List;
import java.util.Set;

/** Published search API over the derived semantic index. */
public interface CapabilityIndex {

    /**
     * @param domains business domains the caller may see; an empty set returns no hits
     */
    List<IndexHit> search(String query, Set<String> domains, int topK);
}
