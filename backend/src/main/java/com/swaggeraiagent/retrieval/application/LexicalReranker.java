package com.swaggeraiagent.retrieval.application;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Cheap keyword-overlap reranker that complements vector similarity (a hybrid-search stand-in until a
 * provider-specific hybrid or cross-encoder reranker is configured behind the same seam).
 */
final class LexicalReranker {

    static final double VECTOR_WEIGHT = 0.7;
    static final double LEXICAL_WEIGHT = 0.3;

    private LexicalReranker() {
    }

    static double combine(double normalizedVectorScore, String query, String candidateText) {
        return VECTOR_WEIGHT * normalizedVectorScore + LEXICAL_WEIGHT * overlap(query, candidateText);
    }

    static double overlap(String query, String candidateText) {
        Set<String> queryTerms = terms(query);
        if (queryTerms.isEmpty()) {
            return 0;
        }
        Set<String> candidateTerms = terms(candidateText);
        long matches = queryTerms.stream().filter(candidateTerms::contains).count();
        return (double) matches / queryTerms.size();
    }

    private static Set<String> terms(String text) {
        String spaced = text.replaceAll("([a-z0-9])([A-Z])", "$1 $2").toLowerCase(Locale.ROOT);
        return Arrays.stream(spaced.split("[^a-z0-9]+"))
                .filter(t -> t.length() > 2)
                .map(t -> t.endsWith("s") && t.length() > 3 ? t.substring(0, t.length() - 1) : t)
                .collect(Collectors.toSet());
    }
}
