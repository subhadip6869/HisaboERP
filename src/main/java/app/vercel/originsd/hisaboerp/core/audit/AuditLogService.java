package app.vercel.originsd.hisaboerp.core.audit;

import app.vercel.originsd.hisaboerp.core.database.TransactionManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Immutable audit log service. Records append-only audit snapshots inside the active ACID transaction.
 */
public final class AuditLogService {

    private static final String INSERT_SQL = """
            INSERT INTO audit_logs (entity_type, entity_id, action, before_snapshot, after_snapshot, performed_by, details)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            """;

    private static final String FIND_BY_ENTITY_SQL = """
            SELECT id, entity_type, entity_id, action, before_snapshot, after_snapshot, performed_by, performed_at, details
            FROM audit_logs
            WHERE entity_type = ? AND entity_id = ?
            ORDER BY id ASC
            """;

    private final TransactionManager transactionManager;

    public AuditLogService(TransactionManager transactionManager) {
        this.transactionManager = Objects.requireNonNull(transactionManager, "transactionManager must not be null");
    }

    /**
     * Appends an immutable audit entry using the caller's active transaction connection.
     */
    public void record(
            Connection conn,
            String entityType,
            long entityId,
            AuditAction action,
            String beforeSnapshot,
            String afterSnapshot,
            String details
    ) throws SQLException {
        Objects.requireNonNull(conn, "conn must not be null");
        Objects.requireNonNull(entityType, "entityType must not be null");
        Objects.requireNonNull(action, "action must not be null");

        try (PreparedStatement ps = conn.prepareStatement(INSERT_SQL)) {
            ps.setString(1, entityType);
            ps.setLong(2, entityId);
            ps.setString(3, action.name());
            ps.setString(4, beforeSnapshot);
            ps.setString(5, afterSnapshot);
            ps.setString(6, "LOCAL_USER");
            ps.setString(7, details);
            ps.executeUpdate();
        }
    }

    /**
     * Appends an immutable audit entry inside its own transaction (or joins the active thread-local transaction).
     */
    public void record(
            String entityType,
            long entityId,
            AuditAction action,
            String beforeSnapshot,
            String afterSnapshot,
            String details
    ) {
        transactionManager.executeVoidInTransaction(
                conn -> record(conn, entityType, entityId, action, beforeSnapshot, afterSnapshot, details)
        );
    }

    /**
     * Reads the immutable audit history for a specific entity.
     */
    public List<AuditLogEntry> findByEntity(String entityType, long entityId) {
        Objects.requireNonNull(entityType, "entityType must not be null");
        return transactionManager.executeReadOnly(conn -> {
            List<AuditLogEntry> entries = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(FIND_BY_ENTITY_SQL)) {
                ps.setString(1, entityType);
                ps.setLong(2, entityId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        entries.add(new AuditLogEntry(
                                rs.getLong("id"),
                                rs.getString("entity_type"),
                                rs.getLong("entity_id"),
                                AuditAction.valueOf(rs.getString("action")),
                                rs.getString("before_snapshot"),
                                rs.getString("after_snapshot"),
                                rs.getString("performed_by"),
                                Instant.now(),
                                rs.getString("details")
                        ));
                    }
                }
            }
            return entries;
        });
    }
}
