package app.vercel.originsd.hisaboerp.core.audit;

import java.time.Instant;
import java.util.Objects;

/**
 * Immutable audit log record capturing before/after snapshots for every accounting mutation.
 */
public record AuditLogEntry(
        long id,
        String entityType,
        long entityId,
        AuditAction action,
        String beforeSnapshot,
        String afterSnapshot,
        String performedBy,
        Instant performedAt,
        String details
) {
    public AuditLogEntry {
        Objects.requireNonNull(entityType, "entityType must not be null");
        Objects.requireNonNull(action, "action must not be null");
        if (performedBy == null || performedBy.isBlank()) {
            performedBy = "LOCAL_USER";
        }
    }
}
