package app.vercel.originsd.hisaboerp.features.updates;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Represents a GitHub Release and its downloadable installer assets.
 */
public record ReleaseInfo(
        String tagName,
        String version,
        String releaseName,
        String releaseNotes,
        String htmlUrl,
        boolean draft,
        boolean prerelease,
        List<ReleaseAsset> assets
) {

    public record ReleaseAsset(String name, String downloadUrl, long sizeBytes) {
    }

    public Optional<ReleaseAsset> findAssetForCurrentOs() {
        return findAssetForOs(System.getProperty("os.name", ""), isRpmBasedLinux());
    }

    public Optional<ReleaseAsset> findAssetForOs(String osName, boolean preferRpm) {
        if (assets == null || assets.isEmpty()) {
            return Optional.empty();
        }
        String os = osName == null ? "" : osName.toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            return findByExtension(".exe").or(() -> findByExtension(".msi"));
        }
        if (os.contains("mac")) {
            return findByExtension(".dmg").or(() -> findByExtension(".pkg"));
        }
        if (preferRpm) {
            return findByExtension(".rpm").or(() -> findByExtension(".deb"));
        }
        return findByExtension(".deb").or(() -> findByExtension(".rpm"));
    }

    private Optional<ReleaseAsset> findByExtension(String extension) {
        String ext = extension.toLowerCase(Locale.ROOT);
        return assets.stream()
                .filter(a -> a.name() != null && a.name().toLowerCase(Locale.ROOT).endsWith(ext))
                .findFirst();
    }

    private static boolean isRpmBasedLinux() {
        return Files.exists(Path.of("/etc/redhat-release"))
                || Files.exists(Path.of("/etc/fedora-release"))
                || (Files.exists(Path.of("/usr/bin/rpm")) && !Files.exists(Path.of("/usr/bin/dpkg")));
    }
}
