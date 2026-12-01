package app.vercel.originsd.hisaboerp.core.database;

/**
 * Unchecked exception wrapping SQLite connection, migration, or transaction failures.
 */
public class DatabaseException extends RuntimeException {

    public DatabaseException(String message) {
        super(message);
    }

    public DatabaseException(String message, Throwable cause) {
        super(message, cause);
    }
}
