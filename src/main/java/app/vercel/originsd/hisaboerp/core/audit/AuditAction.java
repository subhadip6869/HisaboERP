package app.vercel.originsd.hisaboerp.core.audit;

/**
 * Immutable audit trail action types matching the V1 schema constraint.
 */
public enum AuditAction {
    CREATE,
    UPDATE,
    CANCEL,
    DELETE,
    RESTORE
}
