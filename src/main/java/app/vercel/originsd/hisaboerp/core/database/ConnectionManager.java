package app.vercel.originsd.hisaboerp.core.database;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Objects;

/**
 * Manages local embedded SQLite connections for a single company (.hisabo) database.
 * Enforces WAL mode, foreign keys, and busy timeouts on every opened connection.
 */
public final class ConnectionManager implements AutoCloseable {

    private final Path databasePath;
    private final String jdbcUrl;
    private volatile boolean closed;

    public ConnectionManager(Path databasePath) {
        Objects.requireNonNull(databasePath, "databasePath must not be null");
        this.databasePath = databasePath.toAbsolutePath().normalize();
        this.jdbcUrl = "jdbc:sqlite:" + this.databasePath;
        this.closed = false;
    }

    /**
     * Opens a configured SQLite connection to the company's .hisabo database.
     */
    public Connection openConnection() {
        if (closed) {
            throw new DatabaseException("ConnectionManager is already closed for: " + databasePath);
        }
        try {
            Path parent = databasePath.getParent();
            if (parent != null && !Files.exists(parent)) {
                Files.createDirectories(parent);
            }
            Connection conn = DriverManager.getConnection(jdbcUrl);
            configurePragmas(conn);
            return conn;
        } catch (Exception e) {
            throw new DatabaseException("Failed to open SQLite connection at " + databasePath, e);
        }
    }

    private void configurePragmas(Connection conn) throws SQLException {
        try (Statement stmt = conn.createStatement()) {
            stmt.execute("PRAGMA journal_mode = WAL;");
            stmt.execute("PRAGMA synchronous = NORMAL;");
            stmt.execute("PRAGMA foreign_keys = ON;");
            stmt.execute("PRAGMA busy_timeout = 5000;");
        }
    }

    public Path getDatabasePath() {
        return databasePath;
    }

    public String getJdbcUrl() {
        return jdbcUrl;
    }

    public boolean isClosed() {
        return closed;
    }

    @Override
    public void close() {
        this.closed = true;
    }
}
