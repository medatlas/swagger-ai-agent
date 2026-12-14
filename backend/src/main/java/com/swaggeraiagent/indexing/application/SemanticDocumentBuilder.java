package com.swaggeraiagent.indexing.application;

import com.swaggeraiagent.registry.api.CapabilityView;
import java.util.Locale;
import java.util.StringJoiner;
import org.springframework.stereotype.Component;

/** Builds the operation-level semantic document from registry metadata only. */
@Component
public class SemanticDocumentBuilder {

    private static final int MAX_DESCRIPTION = 2000;

    public SemanticDocument build(CapabilityView capability) {
        StringJoiner text = new StringJoiner("\n");
        text.add("Operation: " + humanize(capability.operationId()));
        if (!capability.summary().isBlank()) {
            text.add("Summary: " + capability.summary());
        }
        if (!capability.description().isBlank()) {
            String description = capability.description();
            text.add("Description: " + description.substring(0, Math.min(description.length(), MAX_DESCRIPTION)));
        }
        text.add("Business domain: " + capability.domain().replace('-', ' '));
        text.add("Service: " + capability.serviceId().value().replace('-', ' '));
        if (!capability.tags().isEmpty()) {
            text.add("Tags: " + String.join(", ", capability.tags()));
        }
        text.add("Resource: " + pathWords(capability.path()));
        return new SemanticDocument(capability.id(), capability.currentVersion(), capability.domain(),
                capability.serviceId().value(), SensitiveTextFilter.redact(text.toString()));
    }

    /** {@code getCustomerOrders} becomes {@code get customer orders}. */
    static String humanize(String identifier) {
        return identifier.replaceAll("([a-z0-9])([A-Z])", "$1 $2").replace('_', ' ').replace('-', ' ')
                .toLowerCase(Locale.ROOT);
    }

    private static String pathWords(String path) {
        return path.replaceAll("\\{[^}]*}", " ").replace('/', ' ').replace('-', ' ').replaceAll("\\s+", " ").strip();
    }
}
