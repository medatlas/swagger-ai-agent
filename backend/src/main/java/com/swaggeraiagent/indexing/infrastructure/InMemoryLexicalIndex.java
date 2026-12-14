package com.swaggeraiagent.indexing.infrastructure;

import com.swaggeraiagent.indexing.api.IndexHit;
import com.swaggeraiagent.indexing.application.SemanticDocument;
import com.swaggeraiagent.indexing.application.VectorIndexPort;
import com.swaggeraiagent.shared.domain.CapabilityId;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Dependency-free BM25 index for local development, tests and air-gapped demos. Not a semantic index: production
 * deployments use the Qdrant adapter. State is rebuilt from the registry at startup.
 */
@Component
@ConditionalOnProperty(name = "agent.index.provider", havingValue = "memory", matchIfMissing = true)
class InMemoryLexicalIndex implements VectorIndexPort {

    private static final double K1 = 1.2;
    private static final double B = 0.75;
    private static final Set<String> STOP_WORDS = Set.of("a", "an", "the", "of", "for", "to", "and", "or", "by",
            "in", "on", "is", "are", "with", "what", "which", "me", "my", "i", "please", "show", "find", "get");

    private final Map<CapabilityId, Entry> entries = new ConcurrentHashMap<>();

    @Override
    public void upsert(SemanticDocument document) {
        entries.put(document.id(), new Entry(document, termFrequencies(document.text())));
    }

    @Override
    public void delete(CapabilityId id) {
        entries.remove(id);
    }

    @Override
    public void clear() {
        entries.clear();
    }

    @Override
    public List<IndexHit> search(String query, Set<String> domains, int topK) {
        List<String> terms = tokenize(query);
        List<Entry> candidates = entries.values().stream()
                .filter(e -> domains.contains(e.document().domain()))
                .toList();
        if (terms.isEmpty() || candidates.isEmpty()) {
            return List.of();
        }
        double avgLength = candidates.stream().mapToInt(Entry::length).average().orElse(1);
        Map<String, Long> documentFrequency = new HashMap<>();
        for (String term : Set.copyOf(terms)) {
            documentFrequency.put(term, candidates.stream().filter(e -> e.terms().containsKey(term)).count());
        }
        int n = candidates.size();
        return candidates.stream()
                .map(e -> new IndexHit(e.document().id(), e.document().version(),
                        score(e, terms, documentFrequency, n, avgLength)))
                .filter(hit -> hit.score() > 0)
                .sorted(Comparator.comparingDouble(IndexHit::score).reversed())
                .limit(topK)
                .toList();
    }

    private static double score(Entry entry, List<String> terms, Map<String, Long> df, int n, double avgLength) {
        double score = 0;
        for (String term : terms) {
            int tf = entry.terms().getOrDefault(term, 0);
            if (tf == 0) {
                continue;
            }
            double idf = Math.log(1 + (n - df.get(term) + 0.5) / (df.get(term) + 0.5));
            score += idf * (tf * (K1 + 1)) / (tf + K1 * (1 - B + B * entry.length() / avgLength));
        }
        return score;
    }

    static List<String> tokenize(String text) {
        String spaced = text.replaceAll("([a-z0-9])([A-Z])", "$1 $2").toLowerCase(Locale.ROOT);
        return Arrays.stream(spaced.split("[^a-z0-9]+"))
                .filter(t -> t.length() > 1 && !STOP_WORDS.contains(t))
                .map(InMemoryLexicalIndex::stem)
                .toList();
    }

    /** Minimal plural stemming so "orders" matches "order". */
    private static String stem(String token) {
        if (token.length() > 4 && token.endsWith("ies")) {
            return token.substring(0, token.length() - 3) + "y";
        }
        if (token.length() > 3 && token.endsWith("s") && !token.endsWith("ss")) {
            return token.substring(0, token.length() - 1);
        }
        return token;
    }

    private static Map<String, Integer> termFrequencies(String text) {
        return tokenize(text).stream().collect(Collectors.toMap(t -> t, t -> 1, Integer::sum));
    }

    private record Entry(SemanticDocument document, Map<String, Integer> terms) {
        int length() {
            return terms.values().stream().mapToInt(Integer::intValue).sum();
        }
    }
}
