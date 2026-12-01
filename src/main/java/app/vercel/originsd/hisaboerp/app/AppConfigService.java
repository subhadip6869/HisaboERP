package app.vercel.originsd.hisaboerp.app;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Properties;

/**
 * Persists user-specific application configuration (company data path, theme, last opened company)
 * in {@code app.properties} under the OS-standard user application directory.
 */
public final class AppConfigService {

    public static final String KEY_DATA_DIR = "company.data.directory";
    public static final String KEY_THEME = "ui.theme";
    public static final String KEY_LAST_COMPANY_CODE = "company.last.code";

    private final AppPaths appPaths;
    private final Properties properties = new Properties();

    public AppConfigService(AppPaths appPaths) {
        this.appPaths = Objects.requireNonNull(appPaths, "appPaths must not be null");
        loadOrInitialize();
    }

    private void loadOrInitialize() {
        Path configFile = appPaths.getConfigFile();
        boolean isNew = !Files.exists(configFile);
        if (!isNew) {
            try (InputStream in = Files.newInputStream(configFile)) {
                properties.load(in);
            } catch (IOException e) {
                throw new IllegalStateException("Failed to load app configuration from " + configFile, e);
            }
        }
        properties.putIfAbsent(KEY_DATA_DIR, appPaths.getDefaultCompanyDataDirectory().toString());
        properties.putIfAbsent(KEY_THEME, "tally-classic");
        if (isNew) {
            save();
        }
    }

    public synchronized Path getCompanyDataDirectory() {
        String configured = properties.getProperty(KEY_DATA_DIR);
        if (configured == null || configured.isBlank()) {
            return appPaths.getDefaultCompanyDataDirectory();
        }
        return Path.of(configured).toAbsolutePath().normalize();
    }

    public synchronized void setCompanyDataDirectory(Path directory) {
        Objects.requireNonNull(directory, "directory must not be null");
        properties.setProperty(KEY_DATA_DIR, directory.toAbsolutePath().normalize().toString());
        save();
    }

    public synchronized String getTheme() {
        return properties.getProperty(KEY_THEME, "tally-classic");
    }

    public synchronized void setTheme(String themeName) {
        Objects.requireNonNull(themeName, "themeName must not be null");
        properties.setProperty(KEY_THEME, themeName);
        save();
    }

    public synchronized String getLastCompanyCode() {
        return properties.getProperty(KEY_LAST_COMPANY_CODE, "");
    }

    public synchronized void setLastCompanyCode(String companyCode) {
        properties.setProperty(KEY_LAST_COMPANY_CODE, companyCode == null ? "" : companyCode);
        save();
    }

    public synchronized void save() {
        Path configFile = appPaths.getConfigFile();
        try {
            Files.createDirectories(configFile.getParent());
            try (OutputStream out = Files.newOutputStream(configFile)) {
                properties.store(out, "HisaboERP User Configuration - OriginSD");
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed to save app configuration to " + configFile, e);
        }
    }
}
