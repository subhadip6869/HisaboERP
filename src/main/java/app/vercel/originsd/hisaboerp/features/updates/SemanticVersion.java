package app.vercel.originsd.hisaboerp.features.updates;

import java.util.Objects;

/**
 * Semantic version parser and comparator (e.g. "v1.0.0", "1.2.3", "1.2.3-beta.1").
 */
public final class SemanticVersion implements Comparable<SemanticVersion> {

    private final int major;
    private final int minor;
    private final int patch;
    private final String preRelease;

    private SemanticVersion(int major, int minor, int patch, String preRelease) {
        this.major = major;
        this.minor = minor;
        this.patch = patch;
        this.preRelease = preRelease == null ? "" : preRelease.trim();
    }

    public static SemanticVersion parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Version string must not be blank");
        }
        String cleaned = raw.trim();
        if (cleaned.startsWith("v") || cleaned.startsWith("V")) {
            cleaned = cleaned.substring(1).trim();
        }
        int plusIdx = cleaned.indexOf('+');
        if (plusIdx >= 0) {
            cleaned = cleaned.substring(0, plusIdx);
        }
        String pre = "";
        int dashIdx = cleaned.indexOf('-');
        if (dashIdx >= 0) {
            pre = cleaned.substring(dashIdx + 1);
            cleaned = cleaned.substring(0, dashIdx);
        }

        String[] parts = cleaned.split("\\.");
        int major = parts.length > 0 ? parsePart(parts[0]) : 0;
        int minor = parts.length > 1 ? parsePart(parts[1]) : 0;
        int patch = parts.length > 2 ? parsePart(parts[2]) : 0;
        return new SemanticVersion(major, minor, patch, pre);
    }

    private static int parsePart(String part) {
        String digits = part.replaceAll("[^0-9]", "");
        return digits.isEmpty() ? 0 : Integer.parseInt(digits);
    }

    public static String normalize(String raw) {
        return parse(raw).toString();
    }

    public boolean isNewerThan(SemanticVersion other) {
        return compareTo(other) > 0;
    }

    @Override
    public int compareTo(SemanticVersion other) {
        Objects.requireNonNull(other, "other must not be null");
        int cmp = Integer.compare(this.major, other.major);
        if (cmp != 0) return cmp;
        cmp = Integer.compare(this.minor, other.minor);
        if (cmp != 0) return cmp;
        cmp = Integer.compare(this.patch, other.patch);
        if (cmp != 0) return cmp;

        boolean thisPre = !this.preRelease.isEmpty();
        boolean otherPre = !other.preRelease.isEmpty();
        if (!thisPre && !otherPre) return 0;
        if (!thisPre) return 1;
        if (!otherPre) return -1;
        return this.preRelease.compareToIgnoreCase(other.preRelease);
    }

    @Override
    public String toString() {
        String base = major + "." + minor + "." + patch;
        return preRelease.isEmpty() ? base : base + "-" + preRelease;
    }
}
