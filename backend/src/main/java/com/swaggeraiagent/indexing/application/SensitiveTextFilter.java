package com.swaggeraiagent.indexing.application;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Last line of defence before text is embedded: redacts credential-like strings that sometimes appear in
 * descriptions. Examples are already stripped during ingestion.
 */
final class SensitiveTextFilter {

    private static final String REDACTED = "[redacted]";
    private static final List<Pattern> PATTERNS = List.of(
            Pattern.compile("(?i)bearer\\s+[a-z0-9._~+/=-]{8,}"),
            Pattern.compile("eyJ[a-zA-Z0-9_-]{5,}\\.[a-zA-Z0-9_-]{5,}\\.[a-zA-Z0-9_-]{5,}"),
            Pattern.compile("(?i)(api[_-]?key|secret|password|passwd|token)\\s*[:=]\\s*\\S+"),
            Pattern.compile("AKIA[0-9A-Z]{16}"),
            Pattern.compile("(?i)[a-z][a-z0-9+.-]*://[^\\s/:@]+:[^\\s/@]+@"));

    private SensitiveTextFilter() {
    }

    static String redact(String text) {
        String result = text;
        for (Pattern pattern : PATTERNS) {
            result = pattern.matcher(result).replaceAll(REDACTED);
        }
        return result;
    }
}
