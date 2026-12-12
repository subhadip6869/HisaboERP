package app.vercel.originsd.hisaboerp.app;

import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.SideLabelStyle;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherEntryMode;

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
    public static final String KEY_VOUCHER_SIDE_LABELS = "voucher.side.labels";
    private static final String KEY_VOUCHER_MODE_PREFIX = "voucher.entry.mode.";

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
        properties.putIfAbsent(KEY_THEME, "hisabo-light");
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
        return properties.getProperty(KEY_THEME, "hisabo-light");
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

    public synchronized SideLabelStyle getVoucherSideLabelStyle() {
        String raw = properties.getProperty(KEY_VOUCHER_SIDE_LABELS, SideLabelStyle.DR_CR.name());
        try {
            return SideLabelStyle.valueOf(raw.trim());
        } catch (IllegalArgumentException ignored) {
            return SideLabelStyle.DR_CR;
        }
    }

    public synchronized void setVoucherSideLabelStyle(SideLabelStyle style) {
        Objects.requireNonNull(style, "style must not be null");
        properties.setProperty(KEY_VOUCHER_SIDE_LABELS, style.name());
        save();
    }

    public synchronized VoucherEntryMode getVoucherEntryMode(VoucherParentType type, VoucherEntryMode defaultMode) {
        Objects.requireNonNull(type, "type must not be null");
        String raw = properties.getProperty(KEY_VOUCHER_MODE_PREFIX + type.name());
        if (raw == null || raw.isBlank()) {
            return defaultMode;
        }
        try {
            return VoucherEntryMode.valueOf(raw.trim());
        } catch (IllegalArgumentException ignored) {
            return defaultMode;
        }
    }

    public synchronized void setVoucherEntryMode(VoucherParentType type, VoucherEntryMode mode) {
        Objects.requireNonNull(type, "type must not be null");
        Objects.requireNonNull(mode, "mode must not be null");
        properties.setProperty(KEY_VOUCHER_MODE_PREFIX + type.name(), mode.name());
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
