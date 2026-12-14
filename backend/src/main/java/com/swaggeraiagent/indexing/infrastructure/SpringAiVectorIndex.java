package com.swaggeraiagent.indexing.infrastructure;

import com.swaggeraiagent.indexing.api.IndexHit;
import com.swaggeraiagent.indexing.application.SemanticDocument;
import com.swaggeraiagent.indexing.application.VectorIndexPort;
import com.swaggeraiagent.shared.domain.CapabilityId;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionTextParser;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Spring AI {@link VectorStore} adapter (Qdrant by default). Vector records carry only searchable text and filter
 * metadata; endpoints and schemas stay in the registry.
 */
@Component
@ConditionalOnProperty(name = "agent.index.provider", havingValue = "qdrant")
class SpringAiVectorIndex implements VectorIndexPort {

    private static final Pattern SAFE_DOMAIN = Pattern.compile("^[a-z0-9-]+$");

    private final VectorStore store;
    private final IndexProperties properties;
    private final FilterExpressionTextParser filters = new FilterExpressionTextParser();

    SpringAiVectorIndex(VectorStore store, IndexProperties properties) {
        this.store = store;
        this.properties = properties;
    }

    @Override
    public void upsert(SemanticDocument doc) {
        Map<String, Object> metadata = Map.of(
                "capabilityId", doc.id().value(),
                "version", doc.version(),
                "domain", doc.domain(),
                "serviceId", doc.serviceId(),
                "embeddingModel", properties.embeddingModelId());
        store.add(List.of(new Document(documentId(doc.id()), doc.text(), metadata)));
    }

    @Override
    public void delete(CapabilityId id) {
        store.delete(List.of(documentId(id)));
    }

    @Override
    public List<IndexHit> search(String query, Set<String> domains, int topK) {
        String domainList = domains.stream()
                .filter(d -> SAFE_DOMAIN.matcher(d).matches())
                .map(d -> "'" + d + "'")
                .collect(Collectors.joining(","));
        if (domainList.isEmpty()) {
            return List.of();
        }
        SearchRequest request = SearchRequest.builder()
                .query(query)
                .topK(topK)
                .filterExpression("domain in [" + domainList + "]")
                .build();
        List<Document> documents = Objects.requireNonNullElse(store.similaritySearch(request), List.of());
        return documents.stream()
                .map(d -> new IndexHit(new CapabilityId(String.valueOf(d.getMetadata().get("capabilityId"))),
                        ((Number) d.getMetadata().get("version")).intValue(),
                        d.getScore() == null ? 0 : d.getScore()))
                .toList();
    }

    @Override
    public void clear() {
        store.delete(filters.parse("version >= 0"));
    }

    /** Qdrant point IDs must be UUIDs; derive a stable one from the capability ID. */
    static String documentId(CapabilityId id) {
        return UUID.nameUUIDFromBytes(id.value().getBytes(StandardCharsets.UTF_8)).toString();
    }
}
