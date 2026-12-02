package app.vercel.originsd.hisaboerp.features.updates;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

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

    public enum LinuxPackageType {
        DEB,
        RPM,
        UNKNOWN
    }

    private static final Set<String> DEBIAN_TOKENS = Set.of(
            "debian", "ubuntu", "linuxmint", "mint", "pop", "kali", "elementary", "zorin", "raspbian", "mx"
    );

    private static final Set<String> RPM_TOKENS = Set.of(
            "fedora", "rhel", "centos", "rocky", "almalinux", "alma", "ol", "suse", "opensuse",
            "opensuse-leap", "opensuse-tumbleweed", "sles", "mageia", "nobara"
    );

    public record ReleaseAsset(String name, String downloadUrl, long sizeBytes) {
    }

    public Optional<ReleaseAsset> findAssetForCurrentOs() {
        String osName = System.getProperty("os.name", "");
        String osArch = System.getProperty("os.arch", "");
        LinuxPackageType linuxPkg = isLinux(osName) ? detectCurrentLinuxPackageType() : LinuxPackageType.UNKNOWN;
        return findAssetForOs(osName, osArch, linuxPkg);
    }

    public Optional<ReleaseAsset> findAssetForOs(String osName, boolean preferRpm) {
        return findAssetForOs(
                osName,
                System.getProperty("os.arch", ""),
                preferRpm ? LinuxPackageType.RPM : LinuxPackageType.DEB
        );
    }

    public Optional<ReleaseAsset> findAssetForOs(String osName, String osArch, LinuxPackageType linuxPackageType) {
        if (assets == null || assets.isEmpty()) {
            return Optional.empty();
        }
        String os = osName == null ? "" : osName.toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            return findByExtension(".exe", osArch).or(() -> findByExtension(".msi", osArch));
        }
        if (os.contains("mac") || os.contains("darwin")) {
            return findByExtension(".dmg", osArch).or(() -> findByExtension(".pkg", osArch));
        }
        return switch (linuxPackageType) {
            case RPM -> findByExtension(".rpm", osArch);
            case DEB -> findByExtension(".deb", osArch);
            case UNKNOWN -> findByExtension(".deb", osArch).or(() -> findByExtension(".rpm", osArch));
        };
    }

    private Optional<ReleaseAsset> findByExtension(String extension, String osArch) {
        String ext = extension.toLowerCase(Locale.ROOT);
        List<ReleaseAsset> matchingExt = assets.stream()
                .filter(a -> a.name() != null && a.name().toLowerCase(Locale.ROOT).endsWith(ext))
                .toList();
        if (matchingExt.isEmpty()) {
            return Optional.empty();
        }
        if (matchingExt.size() == 1) {
            return Optional.of(matchingExt.get(0));
        }
        boolean isArm64 = isArm64Arch(osArch);
        return matchingExt.stream()
                .filter(a -> matchesArchitecture(a.name(), isArm64))
                .findFirst()
                .or(() -> Optional.of(matchingExt.get(0)));
    }

    private static boolean matchesArchitecture(String assetName, boolean isArm64) {
        String lower = assetName.toLowerCase(Locale.ROOT);
        boolean assetLooksArm = lower.contains("arm64") || lower.contains("aarch64");
        boolean assetLooksX64 = lower.contains("amd64") || lower.contains("x86_64") || lower.contains("x64");
        if (isArm64) {
            return assetLooksArm || !assetLooksX64;
        }
        return assetLooksX64 || !assetLooksArm;
    }

    private static boolean isArm64Arch(String osArch) {
        String arch = osArch == null ? "" : osArch.toLowerCase(Locale.ROOT);
        return arch.contains("aarch64") || arch.contains("arm64");
    }

    private static boolean isLinux(String osName) {
        String os = osName == null ? "" : osName.toLowerCase(Locale.ROOT);
        return !os.contains("win") && !os.contains("mac") && !os.contains("darwin");
    }

    static LinuxPackageType detectCurrentLinuxPackageType() {
        String osRelease = readFileQuietly(Path.of("/etc/os-release"));
        if (osRelease.isBlank()) {
            osRelease = readFileQuietly(Path.of("/usr/lib/os-release"));
        }
        boolean hasDebianVersion = Files.exists(Path.of("/etc/debian_version"));
        boolean hasRpmRelease = Files.exists(Path.of("/etc/redhat-release"))
                || Files.exists(Path.of("/etc/fedora-release"))
                || Files.exists(Path.of("/etc/SuSE-release"))
                || Files.exists(Path.of("/etc/rocky-release"))
                || Files.exists(Path.of("/etc/almalinux-release"));
        boolean hasDpkg = Files.exists(Path.of("/usr/bin/dpkg")) || Files.exists(Path.of("/bin/dpkg"));
        boolean hasRpm = Files.exists(Path.of("/usr/bin/rpm")) || Files.exists(Path.of("/bin/rpm"));
        return detectLinuxPackageType(osRelease, hasDebianVersion, hasRpmRelease, hasDpkg, hasRpm);
    }

    static LinuxPackageType detectLinuxPackageType(
            String osReleaseContent,
            boolean hasDebianVersion,
            boolean hasRpmRelease,
            boolean hasDpkg,
            boolean hasRpm
    ) {
        if (osReleaseContent != null && !osReleaseContent.isBlank()) {
            for (String line : osReleaseContent.split("\\R")) {
                String trimmed = line.trim();
                if (trimmed.startsWith("ID=") || trimmed.startsWith("ID_LIKE=")) {
                    String value = trimmed.substring(trimmed.indexOf('=') + 1)
                            .replace("\"", "")
                            .replace("'", "")
                            .toLowerCase(Locale.ROOT);
                    for (String token : value.split("[\\s,]+")) {
                        if (RPM_TOKENS.contains(token)) {
                            return LinuxPackageType.RPM;
                        }
                        if (DEBIAN_TOKENS.contains(token)) {
                            return LinuxPackageType.DEB;
                        }
                    }
                }
            }
        }
        if (hasRpmRelease) {
            return LinuxPackageType.RPM;
        }
        if (hasDebianVersion) {
            return LinuxPackageType.DEB;
        }
        if (hasRpm && !hasDpkg) {
            return LinuxPackageType.RPM;
        }
        if (hasDpkg && !hasRpm) {
            return LinuxPackageType.DEB;
        }
        return LinuxPackageType.UNKNOWN;
    }

    private static String readFileQuietly(Path path) {
        try {
            return Files.isReadable(path) ? Files.readString(path) : "";
        } catch (IOException ignored) {
            return "";
        }
    }
}
