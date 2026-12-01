package app.vercel.originsd.hisaboerp.app;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.Objects;

/**
 * Resolves OS-standard, user-specific application data, configuration, and default company database paths:
 * <ul>
 *   <li>Windows: %LOCALAPPDATA%\OriginSD\HisaboERP</li>
 *   <li>macOS:   ~/Library/Application Support/OriginSD/HisaboERP</li>
 *   <li>Linux:   $XDG_DATA_HOME/OriginSD/HisaboERP (fallback ~/.local/share/OriginSD/HisaboERP)</li>
 * </ul>
 */
public final class AppPaths {

    private static final String VENDOR_DIR = "OriginSD";
    private static final String APP_DIR = "HisaboERP";

    private final Path appDataRoot;

    public AppPaths(Path appDataRoot) {
        this.appDataRoot = Objects.requireNonNull(appDataRoot, "appDataRoot must not be null")
                .toAbsolutePath()
                .normalize();
    }

    public static AppPaths resolveDefault() {
        return new AppPaths(resolveOsAppDataRoot(
                System.getProperty("os.name", ""),
                System.getProperty("user.home"),
                System.getenv("LOCALAPPDATA"),
                System.getenv("XDG_DATA_HOME")
        ));
    }

    /**
     * Pure deterministic path resolver for cross-platform testing.
     */
    static Path resolveOsAppDataRoot(String osName, String userHome, String localAppData, String xdgDataHome) {
        String os = osName == null ? "" : osName.toLowerCase(Locale.ROOT);
        Path base;

        if (os.contains("win")) {
            if (localAppData != null && !localAppData.isBlank()) {
                base = Paths.get(localAppData);
            } else {
                base = Paths.get(userHome, "AppData", "Local");
            }
        } else if (os.contains("mac")) {
            base = Paths.get(userHome, "Library", "Application Support");
        } else {
            if (xdgDataHome != null && !xdgDataHome.isBlank()) {
                base = Paths.get(xdgDataHome);
            } else {
                base = Paths.get(userHome, ".local", "share");
            }
        }

        return base.resolve(VENDOR_DIR).resolve(APP_DIR).toAbsolutePath().normalize();
    }

    public Path getAppDataRoot() {
        return appDataRoot;
    }

    public Path getConfigDirectory() {
        return appDataRoot.resolve("config");
    }

    public Path getConfigFile() {
        return getConfigDirectory().resolve("app.properties");
    }

    public Path getDefaultCompanyDataDirectory() {
        return appDataRoot.resolve("data");
    }

    public Path getLogsDirectory() {
        return appDataRoot.resolve("logs");
    }

    /**
     * Ensures the root, config, data, and logs directories exist on disk.
     */
    public void ensureDirectoriesExist() {
        try {
            java.nio.file.Files.createDirectories(appDataRoot);
            java.nio.file.Files.createDirectories(getConfigDirectory());
            java.nio.file.Files.createDirectories(getDefaultCompanyDataDirectory());
            java.nio.file.Files.createDirectories(getLogsDirectory());
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Failed to initialize HisaboERP directories at " + appDataRoot, e);
        }
    }
}
