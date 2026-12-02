package app.vercel.originsd.hisaboerp.features.updates;

import app.vercel.originsd.hisaboerp.app.HisaboApplication;
import app.vercel.originsd.hisaboerp.features.updates.ReleaseInfo.ReleaseAsset;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.BooleanSupplier;

/**
 * Checks GitHub Releases for newer HisaboERP versions, downloads the OS-appropriate
 * installer into the OS temp directory, and launches an elevated/detached upgrade
 * that deletes the temporary installer once installation completes.
 */
public class UpdateService {

    public static final String DEFAULT_LATEST_RELEASE_URL =
            "https://api.github.com/repos/" + HisaboApplication.GITHUB_REPO + "/releases/latest";

    public enum Status {
        UPDATE_AVAILABLE,
        UP_TO_DATE,
        NO_RELEASE_FOUND,
        ERROR
    }

    public record UpdateCheckResult(
            Status status,
            String currentVersion,
            ReleaseInfo release,
            ReleaseAsset matchedAsset,
            String message
    ) {
    }

    @FunctionalInterface
    public interface DownloadProgressListener {
        void onProgress(long bytesDownloaded, long totalBytes);
    }

    private final HttpClient httpClient;
    private final URI latestReleaseUri;

    public UpdateService() {
        this(
                HttpClient.newBuilder()
                        .followRedirects(HttpClient.Redirect.NORMAL)
                        .connectTimeout(Duration.ofSeconds(15))
                        .build(),
                URI.create(DEFAULT_LATEST_RELEASE_URL)
        );
    }

    public UpdateService(HttpClient httpClient, URI latestReleaseUri) {
        this.httpClient = Objects.requireNonNull(httpClient, "httpClient must not be null");
        this.latestReleaseUri = Objects.requireNonNull(latestReleaseUri, "latestReleaseUri must not be null");
    }

    public CompletableFuture<UpdateCheckResult> checkForUpdates(String currentVersion) {
        String normalizedCurrent = SemanticVersion.normalize(currentVersion);
        HttpRequest request = HttpRequest.newBuilder(latestReleaseUri)
                .timeout(Duration.ofSeconds(15))
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", HisaboApplication.APP_NAME + "/" + normalizedCurrent)
                .GET()
                .build();

        return httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenApply(response -> evaluateReleaseResponse(response, normalizedCurrent))
                .exceptionally(ex -> new UpdateCheckResult(
                        Status.ERROR,
                        normalizedCurrent,
                        null,
                        null,
                        "Unable to reach GitHub Releases: " + rootCauseMessage(ex)
                ));
    }

    UpdateCheckResult evaluateReleaseResponse(HttpResponse<String> response, String currentVersion) {
        int code = response.statusCode();
        if (code == 404) {
            return new UpdateCheckResult(
                    Status.NO_RELEASE_FOUND,
                    currentVersion,
                    null,
                    null,
                    "No published GitHub releases found yet. You are running v" + currentVersion + "."
            );
        }
        if (code < 200 || code >= 300) {
            return new UpdateCheckResult(
                    Status.ERROR,
                    currentVersion,
                    null,
                    null,
                    "GitHub Releases returned HTTP " + code + "."
            );
        }

        ReleaseInfo release = GitHubReleaseParser.parseLatestRelease(response.body());
        if (release.draft()) {
            return new UpdateCheckResult(
                    Status.UP_TO_DATE,
                    currentVersion,
                    release,
                    null,
                    "You are running the latest version (v" + currentVersion + ")."
            );
        }

        SemanticVersion current = SemanticVersion.parse(currentVersion);
        SemanticVersion latest = SemanticVersion.parse(release.version());
        if (!latest.isNewerThan(current)) {
            return new UpdateCheckResult(
                    Status.UP_TO_DATE,
                    currentVersion,
                    release,
                    null,
                    "HisaboERP v" + currentVersion + " is up to date."
            );
        }

        Optional<ReleaseAsset> asset = release.findAssetForCurrentOs();
        String msg = asset.isPresent()
                ? "New version v" + release.version() + " is available (" + asset.get().name() + ")."
                : "New version v" + release.version() + " is available on GitHub, but no matching installer asset was found for this OS.";
        return new UpdateCheckResult(
                Status.UPDATE_AVAILABLE,
                currentVersion,
                release,
                asset.orElse(null),
                msg
        );
    }

    public static Path resolveTempUpdateDirectory() {
        String tmpDir = System.getProperty("java.io.tmpdir");
        if (tmpDir == null || tmpDir.isBlank()) {
            tmpDir = System.getProperty("user.home", ".");
        }
        return Path.of(tmpDir, "HisaboERP-Update").toAbsolutePath().normalize();
    }

    public CompletableFuture<Path> downloadAsset(
            ReleaseAsset asset,
            DownloadProgressListener progressListener,
            BooleanSupplier isCancelled
    ) {
        Objects.requireNonNull(asset, "asset must not be null");
        return CompletableFuture.supplyAsync(() -> {
            Path updateDir = resolveTempUpdateDirectory();
            Path partFile = updateDir.resolve(sanitizeFileName(asset.name()) + ".part");
            Path finalFile = updateDir.resolve(sanitizeFileName(asset.name()));
            try {
                Files.createDirectories(updateDir);
                Files.deleteIfExists(partFile);

                HttpRequest request = HttpRequest.newBuilder(URI.create(asset.downloadUrl()))
                        .timeout(Duration.ofMinutes(10))
                        .header("User-Agent", HisaboApplication.APP_NAME + "/" + HisaboApplication.getAppVersion())
                        .GET()
                        .build();

                HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
                if (response.statusCode() < 200 || response.statusCode() >= 300) {
                    throw new IOException("Download failed with HTTP " + response.statusCode());
                }

                long contentLength = response.headers().firstValueAsLong("Content-Length").orElse(asset.sizeBytes());
                try (InputStream in = response.body(); OutputStream out = Files.newOutputStream(partFile)) {
                    byte[] buffer = new byte[16 * 1024];
                    long totalRead = 0;
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        if (isCancelled != null && isCancelled.getAsBoolean()) {
                            throw new IllegalStateException("Download cancelled by user");
                        }
                        out.write(buffer, 0, read);
                        totalRead += read;
                        if (progressListener != null) {
                            progressListener.onProgress(totalRead, contentLength);
                        }
                    }
                }

                Files.move(partFile, finalFile, StandardCopyOption.REPLACE_EXISTING);
                return finalFile;
            } catch (Exception ex) {
                try {
                    Files.deleteIfExists(partFile);
                } catch (IOException ignored) {
                    // Best-effort temp cleanup
                }
                if (ex instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                throw new CompletionException(ex);
            }
        });
    }

    public void launchInstallerAndCleanup(Path installerPath) throws IOException {
        Objects.requireNonNull(installerPath, "installerPath must not be null");
        if (!Files.exists(installerPath)) {
            throw new IOException("Downloaded installer not found: " + installerPath);
        }
        long currentPid = ProcessHandle.current().pid();
        ProcessBuilder pb = buildInstallerProcessBuilder(
                installerPath.toAbsolutePath().normalize(),
                System.getProperty("os.name", ""),
                currentPid
        );
        pb.redirectInput(ProcessBuilder.Redirect.PIPE);
        pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
        pb.redirectError(ProcessBuilder.Redirect.DISCARD);
        pb.start();
    }

    static ProcessBuilder buildInstallerProcessBuilder(Path installerPath, String osName, long currentPid) {
        String os = osName == null ? "" : osName.toLowerCase(Locale.ROOT);
        String absInstaller = installerPath.toAbsolutePath().normalize().toString();

        if (os.contains("win")) {
            String psPath = absInstaller.replace("'", "''");
            String script =
                    "Wait-Process -Id " + currentPid + " -Timeout 30 -ErrorAction SilentlyContinue; " +
                    "try { " +
                    "  $p = Start-Process -FilePath '" + psPath + "' -Wait -PassThru; " +
                    "} finally { " +
                    "  Remove-Item -Force -ErrorAction SilentlyContinue '" + psPath + "'; " +
                    "} " +
                    "$exe = 'C:\\Program Files\\OriginSD\\HisaboERP\\HisaboERP.exe'; " +
                    "if (Test-Path $exe) { Start-Process -FilePath $exe }";
            return new ProcessBuilder(
                    "powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass", "-WindowStyle", "Hidden", "-Command", script
            );
        }

        if (os.contains("mac")) {
            String shPath = absInstaller.replace("'", "'\\''");
            String script;
            if (absInstaller.toLowerCase(Locale.ROOT).endsWith(".pkg")) {
                script =
                        "while kill -0 " + currentPid + " 2>/dev/null; do sleep 0.5; done; " +
                        "osascript -e 'do shell script \"installer -pkg \\\"" + shPath + "\\\" -target /\" with administrator privileges'; " +
                        "rm -f '" + shPath + "'; " +
                        "[ -d '/Applications/OriginSD/HisaboERP.app' ] && open '/Applications/OriginSD/HisaboERP.app'";
            } else {
                script =
                        "while kill -0 " + currentPid + " 2>/dev/null; do sleep 0.5; done; " +
                        "MOUNT_DIR=$(hdiutil attach -nobrowse -readonly '" + shPath + "' | awk '/\\/Volumes\\//{for(i=3;i<=NF;i++) printf \"%s%s\", $i, (i<NF?\" \":\"\"); exit}'); " +
                        "if [ -n \"$MOUNT_DIR\" ] && [ -d \"$MOUNT_DIR/HisaboERP.app\" ]; then " +
                        "  mkdir -p '/Applications/OriginSD' 2>/dev/null || true; " +
                        "  if [ -w '/Applications/OriginSD' ]; then " +
                        "    rm -rf '/Applications/OriginSD/HisaboERP.app' && cp -R \"$MOUNT_DIR/HisaboERP.app\" '/Applications/OriginSD/'; " +
                        "  else " +
                        "    osascript -e \"do shell script \\\"mkdir -p '/Applications/OriginSD' && rm -rf '/Applications/OriginSD/HisaboERP.app' && cp -R '$MOUNT_DIR/HisaboERP.app' '/Applications/OriginSD/'\\\" with administrator privileges\"; " +
                        "  fi; " +
                        "  hdiutil detach \"$MOUNT_DIR\" -quiet || true; " +
                        "fi; " +
                        "rm -f '" + shPath + "'; " +
                        "[ -d '/Applications/OriginSD/HisaboERP.app' ] && open '/Applications/OriginSD/HisaboERP.app'";
            }
            return new ProcessBuilder("/bin/sh", "-c", script);
        }

        // Linux (.deb / .rpm)
        String shPath = absInstaller.replace("'", "'\\''");
        List<String> installCmd;
        if (absInstaller.toLowerCase(Locale.ROOT).endsWith(".rpm")) {
            installCmd = List.of(
                    "while kill -0 " + currentPid + " 2>/dev/null; do sleep 0.5; done; " +
                    "if command -v dnf >/dev/null 2>&1; then pkexec dnf install -y '" + shPath + "'; " +
                    "else pkexec rpm -Uvh '" + shPath + "'; fi; " +
                    "rm -f '" + shPath + "'; " +
                    "if [ -x '/opt/OriginSD/HisaboERP/bin/HisaboERP' ]; then nohup '/opt/OriginSD/HisaboERP/bin/HisaboERP' >/dev/null 2>&1 & fi"
            );
        } else {
            installCmd = List.of(
                    "while kill -0 " + currentPid + " 2>/dev/null; do sleep 0.5; done; " +
                    "pkexec dpkg -i '" + shPath + "' || pkexec apt-get install -y '" + shPath + "'; " +
                    "rm -f '" + shPath + "'; " +
                    "if [ -x '/opt/OriginSD/HisaboERP/bin/HisaboERP' ]; then nohup '/opt/OriginSD/HisaboERP/bin/HisaboERP' >/dev/null 2>&1 & fi"
            );
        }
        return new ProcessBuilder("/bin/sh", "-c", installCmd.get(0));
    }

    private static String sanitizeFileName(String raw) {
        return Path.of(raw).getFileName().toString().replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private static String rootCauseMessage(Throwable ex) {
        Throwable cur = ex;
        while (cur.getCause() != null) {
            cur = cur.getCause();
        }
        return cur.getMessage() != null ? cur.getMessage() : cur.getClass().getSimpleName();
    }
}
