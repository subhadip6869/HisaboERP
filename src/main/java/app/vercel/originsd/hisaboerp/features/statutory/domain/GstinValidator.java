package app.vercel.originsd.hisaboerp.features.statutory.domain;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Validates Indian 15-character GSTIN format and extracts the 2-digit State Code.
 */
public final class GstinValidator {

    private static final Pattern GSTIN_PATTERN =
            Pattern.compile("^[0-3][0-9][A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$");

    private GstinValidator() {
    }

    public static boolean isValid(String gstin) {
        if (gstin == null || gstin.isBlank()) {
            return false;
        }
        return GSTIN_PATTERN.matcher(gstin.trim().toUpperCase()).matches();
    }

    public static Optional<String> extractStateCode(String gstin) {
        if (!isValid(gstin)) {
            return Optional.empty();
        }
        return Optional.of(gstin.trim().substring(0, 2));
    }
}
