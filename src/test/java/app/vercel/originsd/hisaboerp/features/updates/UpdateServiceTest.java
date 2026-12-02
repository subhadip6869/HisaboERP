package app.vercel.originsd.hisaboerp.features.updates;

import app.vercel.originsd.hisaboerp.features.updates.ReleaseInfo.LinuxPackageType;
import app.vercel.originsd.hisaboerp.features.updates.ReleaseInfo.ReleaseAsset;
import app.vercel.originsd.hisaboerp.features.updates.UpdateService.Status;
import app.vercel.originsd.hisaboerp.features.updates.UpdateService.UpdateCheckResult;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

class UpdateServiceTest {

    @Test
    void semanticVersionComparesReleasesProperly() {
        assertThat(SemanticVersion.parse("v1.0.1").isNewerThan(SemanticVersion.parse("1.0.0"))).isTrue();
        assertThat(SemanticVersion.parse("1.2.0").isNewerThan(SemanticVersion.parse("1.2.0-beta.1"))).isTrue();
        assertThat(SemanticVersion.parse("1.0.0").compareTo(SemanticVersion.parse("v1.0.0"))).isZero();
        assertThat(SemanticVersion.parse("1.0.0").isNewerThan(SemanticVersion.parse("2.0.0"))).isFalse();
    }

    @Test
    void parserExtractsReleaseAndOsAssetsFromGitHubJson() {
        String json = """
                {
                  "tag_name": "v1.1.0",
                  "name": "HisaboERP v1.1.0",
                  "body": "Line 1\\nLine 2 \\"quoted\\"",
                  "html_url": "https://github.com/subhadip6869/HisaboERP/releases/tag/v1.1.0",
                  "draft": false,
                  "prerelease": false,
                  "assets": [
                    {
                      "name": "HisaboERP-1.1.0.exe",
                      "browser_download_url": "https://example.test/HisaboERP-1.1.0.exe",
                      "size": 102400
                    },
                    {
                      "name": "HisaboERP-1.1.0.dmg",
                      "browser_download_url": "https://example.test/HisaboERP-1.1.0.dmg",
                      "size": 204800
                    },
                    {
                      "name": "hisaboerp_1.1.0-1_amd64.deb",
                      "browser_download_url": "https://example.test/hisaboerp_1.1.0-1_amd64.deb",
                      "size": 307200
                    },
                    {
                      "name": "hisaboerp-1.1.0-1.x86_64.rpm",
                      "browser_download_url": "https://example.test/hisaboerp-1.1.0-1.x86_64.rpm",
                      "size": 307200
                    }
                  ]
                }
                """;

        ReleaseInfo release = GitHubReleaseParser.parseLatestRelease(json);
        assertThat(release.tagName()).isEqualTo("v1.1.0");
        assertThat(release.version()).isEqualTo("1.1.0");
        assertThat(release.releaseNotes()).isEqualTo("Line 1\nLine 2 \"quoted\"");
        assertThat(release.findAssetForOs("Windows 11", false)).get().extracting(ReleaseAsset::name)
                .isEqualTo("HisaboERP-1.1.0.exe");
        assertThat(release.findAssetForOs("Mac OS X", false)).get().extracting(ReleaseAsset::name)
                .isEqualTo("HisaboERP-1.1.0.dmg");
        assertThat(release.findAssetForOs("Linux", false)).get().extracting(ReleaseAsset::name)
                .isEqualTo("hisaboerp_1.1.0-1_amd64.deb");
        assertThat(release.findAssetForOs("Linux", true)).get().extracting(ReleaseAsset::name)
                .isEqualTo("hisaboerp-1.1.0-1.x86_64.rpm");
    }

    @Test
    void checkForUpdatesAndDownloadToTempDirectoryWorksEndToEnd() throws Exception {
        byte[] payload = "FAKE-INSTALLER-PAYLOAD-DATA".getBytes(StandardCharsets.UTF_8);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        int port = server.getAddress().getPort();

        server.createContext("/releases/latest", exchange -> {
            String assetExt = System.getProperty("os.name", "").toLowerCase().contains("win") ? ".exe"
                    : System.getProperty("os.name", "").toLowerCase().contains("mac") ? ".dmg" : ".deb";
            String assetName = "HisaboERP-1.2.0-test" + assetExt;
            String body = """
                    {
                      "tag_name": "v1.2.0",
                      "name": "v1.2.0",
                      "body": "Bug fixes",
                      "html_url": "http://127.0.0.1:%d/release",
                      "draft": false,
                      "prerelease": false,
                      "assets": [
                        {
                          "name": "%s",
                          "browser_download_url": "http://127.0.0.1:%d/download/%s",
                          "size": %d
                        }
                      ]
                    }
                    """.formatted(port, assetName, port, assetName, payload.length);
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });

        server.createContext("/download/", exchange -> {
            exchange.getResponseHeaders().add("Content-Length", String.valueOf(payload.length));
            exchange.sendResponseHeaders(200, payload.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(payload);
            }
        });

        server.start();
        Path downloaded = null;
        try {
            UpdateService service = new UpdateService(
                    HttpClient.newHttpClient(),
                    URI.create("http://127.0.0.1:" + port + "/releases/latest")
            );
            UpdateCheckResult check = service.checkForUpdates("1.0.0").join();
            assertThat(check.status()).isEqualTo(Status.UPDATE_AVAILABLE);
            assertThat(check.matchedAsset()).isNotNull();

            AtomicLong lastBytes = new AtomicLong();
            downloaded = service.downloadAsset(
                    check.matchedAsset(),
                    (bytesRead, total) -> lastBytes.set(bytesRead),
                    new AtomicBoolean(false)::get
            ).join();

            assertThat(downloaded.getParent()).isEqualTo(UpdateService.resolveTempUpdateDirectory());
            assertThat(Files.readAllBytes(downloaded)).isEqualTo(payload);
            assertThat(lastBytes.get()).isEqualTo(payload.length);
        } finally {
            server.stop(0);
            if (downloaded != null) {
                Files.deleteIfExists(downloaded);
            }
        }
    }

    @Test
    void installerCommandsCleanUpDownloadedFileAfterInstall() throws IOException {
        Path winInstaller = Path.of("C:\\Temp\\HisaboERP-1.1.0.exe");
        List<String> winCmd = UpdateService.buildInstallerProcessBuilder(winInstaller, "Windows 11", 1234L).command();
        assertThat(winCmd.get(0)).isEqualTo("powershell.exe");
        assertThat(winCmd.get(winCmd.size() - 1))
                .contains("Start-Process")
                .contains("Remove-Item -Force");

        Path macInstaller = Path.of("/tmp/HisaboERP-1.1.0.dmg");
        List<String> macCmd = UpdateService.buildInstallerProcessBuilder(macInstaller, "Mac OS X", 1234L).command();
        assertThat(macCmd.get(0)).isEqualTo("/bin/sh");
        assertThat(macCmd.get(2))
                .contains("hdiutil attach")
                .contains("rm -f");

        Path debInstaller = Path.of("/tmp/hisaboerp_1.1.0-1_amd64.deb");
        List<String> linuxCmd = UpdateService.buildInstallerProcessBuilder(debInstaller, "Linux", 1234L).command();
        assertThat(linuxCmd.get(0)).isEqualTo("/bin/sh");
        assertThat(linuxCmd.get(2))
                .contains("pkexec dpkg -i")
                .contains("rm -f");
    }

    @Test
    void detectsDebianAndFedoraDistrosAndRejectsIncompatibleLinuxPackages() {
        String ubuntuOsRelease = """
                NAME="Ubuntu"
                ID=ubuntu
                ID_LIKE=debian
                """;
        String fedoraOsRelease = """
                NAME="Fedora Linux"
                ID=fedora
                """;
        String rockyOsRelease = """
                NAME="Rocky Linux"
                ID="rocky"
                ID_LIKE="rhel centos fedora"
                """;

        assertThat(ReleaseInfo.detectLinuxPackageType(ubuntuOsRelease, false, false, false, false))
                .isEqualTo(LinuxPackageType.DEB);
        assertThat(ReleaseInfo.detectLinuxPackageType(fedoraOsRelease, false, false, false, false))
                .isEqualTo(LinuxPackageType.RPM);
        assertThat(ReleaseInfo.detectLinuxPackageType(rockyOsRelease, false, false, false, false))
                .isEqualTo(LinuxPackageType.RPM);

        ReleaseInfo onlyDeb = new ReleaseInfo(
                "v1.1.0", "1.1.0", "v1.1.0", "", "", false, false,
                List.of(new ReleaseAsset("hisaboerp_1.1.0-1_amd64.deb", "https://example.test/app.deb", 100))
        );
        assertThat(onlyDeb.findAssetForOs("Linux", "amd64", LinuxPackageType.RPM)).isEmpty();
        assertThat(onlyDeb.findAssetForOs("Linux", "amd64", LinuxPackageType.DEB)).isPresent();
    }
}
