package app.vercel.originsd.hisaboerp.core.database;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Objects;

/**
 * ACID transaction boundary wrapper around a per-company ConnectionManager.
 * Supports reentrant participation so nested service calls share the same atomic transaction.
 */
public final class TransactionManager {

    @FunctionalInterface
    public interface SqlFunction<T> {
        T apply(Connection connection) throws SQLException;
    }

    @FunctionalInterface
    public interface SqlConsumer {
        void accept(Connection connection) throws SQLException;
    }

    private final ConnectionManager connectionManager;
    private final ThreadLocal<Connection> activeTransactionConnection = new ThreadLocal<>();

    public TransactionManager(ConnectionManager connectionManager) {
        this.connectionManager = Objects.requireNonNull(connectionManager, "connectionManager must not be null");
    }

    /**
     * Executes work inside an atomic ACID SQLite transaction.
     * Commits if successful; rolls back on any exception.
     */
    public <T> T executeInTransaction(SqlFunction<T> work) {
        Objects.requireNonNull(work, "work must not be null");

        Connection existing = activeTransactionConnection.get();
        if (existing != null) {
            try {
                return work.apply(existing);
            } catch (SQLException e) {
                throw new DatabaseException("Database operation failed inside active transaction", e);
            }
        }

        Connection conn = connectionManager.openConnection();
        activeTransactionConnection.set(conn);
        try {
            conn.setAutoCommit(false);
            T result = work.apply(conn);
            conn.commit();
            return result;
        } catch (Throwable t) {
            rollbackQuietly(conn, t);
            if (t instanceof RuntimeException re) {
                throw re;
            }
            throw new DatabaseException("Transaction rolled back due to failure", t);
        } finally {
            activeTransactionConnection.remove();
            restoreAutoCommitAndClose(conn);
        }
    }

    /**
     * Executes void work inside an atomic ACID SQLite transaction.
     */
    public void executeVoidInTransaction(SqlConsumer work) {
        Objects.requireNonNull(work, "work must not be null");
        executeInTransaction(conn -> {
            work.accept(conn);
            return null;
        });
    }

    /**
     * Executes read-only work using the active transaction connection if present,
     * or a fresh connection otherwise.
     */
    public <T> T executeReadOnly(SqlFunction<T> work) {
        Objects.requireNonNull(work, "work must not be null");
        Connection existing = activeTransactionConnection.get();
        if (existing != null) {
            try {
                return work.apply(existing);
            } catch (SQLException e) {
                throw new DatabaseException("Read query failed inside active transaction", e);
            }
        }
        try (Connection conn = connectionManager.openConnection()) {
            return work.apply(conn);
        } catch (SQLException e) {
            throw new DatabaseException("Read query failed", e);
        }
    }

    private void rollbackQuietly(Connection conn, Throwable original) {
        try {
            conn.rollback();
        } catch (SQLException rollbackEx) {
            original.addSuppressed(rollbackEx);
        }
    }

    private void restoreAutoCommitAndClose(Connection conn) {
        try {
            if (!conn.isClosed()) {
                conn.setAutoCommit(true);
                conn.close();
            }
        } catch (SQLException ignored) {
            // Closing connection in finally block
        }
    }
}
