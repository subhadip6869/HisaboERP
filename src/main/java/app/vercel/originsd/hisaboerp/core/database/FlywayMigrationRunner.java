package app.vercel.originsd.hisaboerp.core.database;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.logging.Logger;

/**
 * Executes versioned Flyway SQLite schema migrations per company (.hisabo) database.
 */
public final class FlywayMigrationRunner {

    private static final Logger LOGGER = Logger.getLogger(FlywayMigrationRunner.class.getName());
    private static final String MIGRATION_LOCATION = "classpath:app/vercel/originsd/hisaboerp/db/migration";

    private FlywayMigrationRunner() {
    }

    /**
     * Ensures parent directories exist and applies all pending Flyway migrations to the company database.
     */
    public static MigrateResult migrate(Path databasePath) {
        Objects.requireNonNull(databasePath, "databasePath must not be null");
        Path normalized = databasePath.toAbsolutePath().normalize();
        try {
            Path parent = normalized.getParent();
            if (parent != null && !Files.exists(parent)) {
                Files.createDirectories(parent);
            }
            String jdbcUrl = "jdbc:sqlite:" + normalized;
            Flyway flyway = Flyway.configure()
                    .dataSource(jdbcUrl, null, null)
                    .locations(MIGRATION_LOCATION)
                    .baselineOnMigrate(true)
                    .load();

            MigrateResult result = flyway.migrate();
            LOGGER.info(() -> String.format(
                    "Flyway migrated %s: %d migration(s) applied, target version=%s",
                    normalized.getFileName(),
                    result.migrationsExecuted,
                    result.targetSchemaVersion
            ));
            return result;
        } catch (Exception e) {
            throw new DatabaseException("Flyway migration failed for " + normalized, e);
        }
    }
}
