package app.vercel.originsd.hisaboerp.app;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class AppPathsTest {

    @TempDir
    Path tempDir;

    @Test
    void resolvesWindowsMacOsAndLinuxStandardDirectories() {
        Path win = AppPaths.resolveOsAppDataRoot("Windows 11", "C:\\Users\\subha", "C:\\Users\\subha\\AppData\\Local", null);
        assertThat(win.toString()).endsWith("OriginSD\\HisaboERP".replace("\\", java.io.File.separator));

        Path mac = AppPaths.resolveOsAppDataRoot("Mac OS X", "/Users/subha", null, null);
        assertThat(mac.toString()).contains("Library").endsWith("OriginSD" + java.io.File.separator + "HisaboERP");

        Path linux = AppPaths.resolveOsAppDataRoot("Linux", "/home/subha", null, null);
        assertThat(linux.toString()).contains(".local").endsWith("OriginSD" + java.io.File.separator + "HisaboERP");
    }

    @Test
    void persistsCompanyDataDirectoryAndThemeInConfigFile() {
        AppPaths paths = new AppPaths(tempDir);
        paths.ensureDirectoriesExist();
        AppConfigService config = new AppConfigService(paths);

        assertThat(paths.getConfigFile()).exists();
        assertThat(paths.getDefaultCompanyDataDirectory()).isDirectory();
        assertThat(paths.getLogsDirectory()).isDirectory();
        assertThat(config.getCompanyDataDirectory()).isEqualTo(tempDir.resolve("data"));
        assertThat(config.getTheme()).isEqualTo("tally-classic");

        Path customData = tempDir.resolve("custom-hisabo-data");
        config.setCompanyDataDirectory(customData);
        config.setTheme("enterprise-dark");

        AppConfigService reloaded = new AppConfigService(paths);
        assertThat(reloaded.getCompanyDataDirectory()).isEqualTo(customData);
        assertThat(reloaded.getTheme()).isEqualTo("enterprise-dark");
    }
}
