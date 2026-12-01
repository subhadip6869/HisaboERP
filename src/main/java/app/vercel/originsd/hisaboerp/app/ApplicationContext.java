package app.vercel.originsd.hisaboerp.app;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Objects;

/**
 * Lightweight manual Constructor-Injection container for HisaboERP.
 * Keeps startup under 2 seconds with zero reflection or framework overhead.
 */
public final class ApplicationContext {

    private final Path defaultDataDirectory;

    private ApplicationContext(Path defaultDataDirectory) {
        this.defaultDataDirectory = Objects.requireNonNull(defaultDataDirectory, "defaultDataDirectory");
    }

    /**
     * Bootstraps core services and resolves the default local Tally-style data directory.
     */
    public static ApplicationContext bootstrap() {
        Path defaultDir = Paths.get(System.getProperty("user.home"), "Documents", "HisaboData");
        return new ApplicationContext(defaultDir);
    }

    public Path getDefaultDataDirectory() {
        return defaultDataDirectory;
    }

    /**
     * Releases any open resources cleanly on application exit.
     */
    public void shutdown() {
        // Core connection managers and background executors will be closed here as phases progress.
    }
}
