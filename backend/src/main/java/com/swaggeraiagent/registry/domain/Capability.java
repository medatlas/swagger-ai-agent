package com.swaggeraiagent.registry.domain;

import com.swaggeraiagent.registry.api.ApprovalState;
import com.swaggeraiagent.registry.api.Lifecycle;
import com.swaggeraiagent.registry.api.NormalizedOperation;
import com.swaggeraiagent.shared.domain.CapabilityId;
import com.swaggeraiagent.shared.domain.RiskLevel;
import com.swaggeraiagent.shared.error.ErrorCode;
import com.swaggeraiagent.shared.error.PlatformException;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Capability aggregate. Immutable: every transition returns a new instance, persisted with optimistic locking via
 * {@code rowVersion}. Approval always refers to an exact contract version.
 */
public record Capability(
        CapabilityId id,
        String domain,
        Lifecycle lifecycle,
        int currentVersion,
        Integer approvedVersion,
        Integer rejectedVersion,
        RiskLevel riskLevel,
        String summary,
        String description,
        List<String> tags,
        String method,
        String path,
        String contractHash,
        String semanticHash,
        Instant createdAt,
        Instant updatedAt,
        long rowVersion) {

    public Capability {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(lifecycle, "lifecycle");
        Objects.requireNonNull(riskLevel, "riskLevel");
        tags = List.copyOf(tags);
    }

    /** A newly discovered operation: version 1, never executable until approved. */
    public static Capability discovered(CapabilityId id, String domain, NormalizedOperation op, Instant now) {
        return new Capability(id, domain, lifecycleOf(op), 1, null, null, op.suggestedRisk(), op.summary(),
                op.description(), op.tags(), op.contract().method(), op.contract().pathTemplate(),
                op.contractHash(), op.semanticHash(), now, now, 0);
    }

    public ChangeKind classify(NormalizedOperation op, String newDomain) {
        if (!contractHash.equals(op.contractHash())) {
            return ChangeKind.CONTRACT_CHANGED;
        }
        if (lifecycle == Lifecycle.REMOVED) {
            return ChangeKind.REACTIVATED;
        }
        boolean metadataChanged = !semanticHash.equals(op.semanticHash())
                || !Objects.equals(domain, newDomain)
                || lifecycle != lifecycleOf(op);
        return metadataChanged ? ChangeKind.METADATA_CHANGED : ChangeKind.UNCHANGED;
    }

    public Capability apply(NormalizedOperation op, String newDomain, ChangeKind kind, Instant now) {
        return switch (kind) {
            case UNCHANGED -> this;
            case METADATA_CHANGED -> new Capability(id, newDomain, lifecycleOf(op), currentVersion, approvedVersion,
                    rejectedVersion, riskLevel, op.summary(), op.description(), op.tags(), method, path,
                    contractHash, op.semanticHash(), createdAt, now, rowVersion);
            case CONTRACT_CHANGED -> new Capability(id, newDomain, lifecycleOf(op), currentVersion + 1,
                    approvedVersion, rejectedVersion, op.suggestedRisk(), op.summary(), op.description(), op.tags(),
                    op.contract().method(), op.contract().pathTemplate(), op.contractHash(), op.semanticHash(),
                    createdAt, now, rowVersion);
            case REACTIVATED -> new Capability(id, newDomain, lifecycleOf(op), currentVersion, null, null,
                    riskLevel, op.summary(), op.description(), op.tags(), method, path, contractHash,
                    op.semanticHash(), createdAt, now, rowVersion);
        };
    }

    public Capability markRemoved(Instant now) {
        return new Capability(id, domain, Lifecycle.REMOVED, currentVersion, approvedVersion, rejectedVersion,
                riskLevel, summary, description, tags, method, path, contractHash, semanticHash, createdAt, now,
                rowVersion);
    }

    public Capability approve(int version, Instant now) {
        requireDecidable(version);
        return new Capability(id, domain, lifecycle, currentVersion, version, null, riskLevel, summary,
                description, tags, method, path, contractHash, semanticHash, createdAt, now, rowVersion);
    }

    public Capability reject(int version, Instant now) {
        requireDecidable(version);
        Integer stillApproved = Objects.equals(approvedVersion, version) ? null : approvedVersion;
        return new Capability(id, domain, lifecycle, currentVersion, stillApproved, version, riskLevel, summary,
                description, tags, method, path, contractHash, semanticHash, createdAt, now, rowVersion);
    }

    public ApprovalState approvalState() {
        if (Objects.equals(approvedVersion, currentVersion)) {
            return ApprovalState.APPROVED;
        }
        if (Objects.equals(rejectedVersion, currentVersion)) {
            return ApprovalState.REJECTED;
        }
        return ApprovalState.PENDING_APPROVAL;
    }

    /** Invariant 3: active, approved and the requested version equals the current version. */
    public boolean isExecutableAt(int version) {
        return lifecycle == Lifecycle.ACTIVE && approvalState() == ApprovalState.APPROVED
                && version == currentVersion;
    }

    private void requireDecidable(int version) {
        if (version != currentVersion) {
            throw new PlatformException(ErrorCode.STALE_CAPABILITY, "Version " + version + " of " + id
                    + " is not the current version (" + currentVersion + ")");
        }
        if (lifecycle == Lifecycle.REMOVED) {
            throw new PlatformException(ErrorCode.CONFLICT, id + " has been removed from its source");
        }
    }

    private static Lifecycle lifecycleOf(NormalizedOperation op) {
        return op.deprecated() ? Lifecycle.DEPRECATED : Lifecycle.ACTIVE;
    }
}
