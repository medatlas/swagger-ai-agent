package com.swaggeraiagent.indexing.application;

import com.swaggeraiagent.indexing.api.CapabilityIndex;
import com.swaggeraiagent.indexing.api.IndexHit;
import com.swaggeraiagent.indexing.api.IndexMaintenance;
import com.swaggeraiagent.registry.api.ApprovalState;
import com.swaggeraiagent.registry.api.CapabilityRegistry;
import com.swaggeraiagent.registry.api.CapabilityView;
import com.swaggeraiagent.registry.api.IndexChange;
import com.swaggeraiagent.registry.api.Lifecycle;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Keeps the index in step with the registry. Only ACTIVE + APPROVED capabilities are indexed, so unapproved or
 * deprecated operations are never even retrievable; retrieval re-checks the registry regardless.
 */
@Service
class IndexService implements CapabilityIndex, IndexMaintenance {

    private static final Logger log = LoggerFactory.getLogger(IndexService.class);
    private static final int BATCH_SIZE = 100;

    private final CapabilityRegistry registry;
    private final VectorIndexPort index;
    private final SemanticDocumentBuilder documents;

    IndexService(CapabilityRegistry registry, VectorIndexPort index, SemanticDocumentBuilder documents) {
        this.registry = registry;
        this.index = index;
        this.documents = documents;
    }

    @Override
    public List<IndexHit> search(String query, Set<String> domains, int topK) {
        if (query == null || query.isBlank() || domains.isEmpty()) {
            return List.of();
        }
        return index.search(query, domains, Math.clamp(topK, 1, 50));
    }

    @Override
    public synchronized int synchronizePending() {
        int processed = 0;
        for (IndexChange change : registry.pendingIndexChanges(BATCH_SIZE)) {
            try {
                Optional<CapabilityView> capability = registry.find(change.capabilityId());
                if (capability.isPresent() && isIndexable(capability.get())) {
                    index.upsert(documents.build(capability.get()));
                } else {
                    index.delete(change.capabilityId());
                }
                registry.markIndexed(change.id());
                processed++;
            } catch (RuntimeException e) {
                log.warn("Index sync failed for {} (attempt {}): {}", change.capabilityId(), change.attempts() + 1,
                        e.getMessage());
                registry.markIndexFailed(change.id(), e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        }
        return processed;
    }

    @Override
    public synchronized int rebuild() {
        index.clear();
        int count = 0;
        for (CapabilityView capability : registry.listIndexable()) {
            if (isIndexable(capability)) {
                index.upsert(documents.build(capability));
                count++;
            }
        }
        log.info("Rebuilt capability index with {} documents", count);
        return count;
    }

    static boolean isIndexable(CapabilityView capability) {
        return capability.lifecycle() == Lifecycle.ACTIVE && capability.approvalState() == ApprovalState.APPROVED;
    }
}
