package app.vercel.originsd.hisaboerp.features.statutory.domain;

import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Validates Indian 15-character GSTIN format and Mod-36 checksum, and extracts
 * the 2-digit State Code, official State/UT Name, and 10-character PAN.
 */
public final class GstinValidator {

    private static final Pattern GSTIN_PATTERN =
            Pattern.compile("^[0-39][0-9][A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$");

    private static final String CHECKSUM_ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";

    private static final Map<String, String> STATE_CODES = Map.ofEntries(
            Map.entry("01", "Jammu & Kashmir"),
            Map.entry("02", "Himachal Pradesh"),
            Map.entry("03", "Punjab"),
            Map.entry("04", "Chandigarh"),
            Map.entry("05", "Uttarakhand"),
            Map.entry("06", "Haryana"),
            Map.entry("07", "Delhi"),
            Map.entry("08", "Rajasthan"),
            Map.entry("09", "Uttar Pradesh"),
            Map.entry("10", "Bihar"),
            Map.entry("11", "Sikkim"),
            Map.entry("12", "Arunachal Pradesh"),
            Map.entry("13", "Nagaland"),
            Map.entry("14", "Manipur"),
            Map.entry("15", "Mizoram"),
            Map.entry("16", "Tripura"),
            Map.entry("17", "Meghalaya"),
            Map.entry("18", "Assam"),
            Map.entry("19", "West Bengal"),
            Map.entry("20", "Jharkhand"),
            Map.entry("21", "Odisha"),
            Map.entry("22", "Chhattisgarh"),
            Map.entry("23", "Madhya Pradesh"),
            Map.entry("24", "Gujarat"),
            Map.entry("25", "Daman & Diu"),
            Map.entry("26", "Dadra & Nagar Haveli and Daman & Diu"),
            Map.entry("27", "Maharashtra"),
            Map.entry("29", "Karnataka"),
            Map.entry("30", "Goa"),
            Map.entry("31", "Lakshadweep"),
            Map.entry("32", "Kerala"),
            Map.entry("33", "Tamil Nadu"),
            Map.entry("34", "Puducherry"),
            Map.entry("35", "Andaman & Nicobar Islands"),
            Map.entry("36", "Telangana"),
            Map.entry("37", "Andhra Pradesh"),
            Map.entry("38", "Ladakh"),
            Map.entry("97", "Other Territory"),
            Map.entry("99", "Centre Jurisdiction")
    );

    public record GstinDetails(
            boolean formatValid,
            boolean checksumValid,
            String normalizedGstin,
            String stateCode,
            String stateName,
            String pan,
            Optional<Character> expectedCheckDigit
    ) {
    }

    private GstinValidator() {
    }

    public static String normalize(String gstin) {
        return gstin == null ? "" : gstin.trim().toUpperCase();
    }

    public static boolean isValid(String gstin) {
        String normalized = normalize(gstin);
        if (normalized.length() != 15) {
            return false;
        }
        return GSTIN_PATTERN.matcher(normalized).matches();
    }

    /**
     * Validates both 15-character GSTIN syntax and the official GSTN Mod-36 checksum digit.
     */
    public static boolean isValidStrict(String gstin) {
        return isValid(gstin) && isChecksumValid(gstin);
    }

    public static boolean isChecksumValid(String gstin) {
        String normalized = normalize(gstin);
        if (!isValid(normalized)) {
            return false;
        }
        Optional<Character> expected = computeCheckDigit(normalized.substring(0, 14));
        return expected.isPresent() && expected.get() == normalized.charAt(14);
    }

    /**
     * Computes the 15th GSTIN check character from the first 14 alphanumeric characters using Mod-36.
     */
    public static Optional<Character> computeCheckDigit(String first14Chars) {
        String s = normalize(first14Chars);
        if (s.length() != 14) {
            return Optional.empty();
        }
        int sum = 0;
        for (int i = 0; i < 14; i++) {
            int codePoint = CHECKSUM_ALPHABET.indexOf(s.charAt(i));
            if (codePoint < 0) {
                return Optional.empty();
            }
            int factor = (i % 2 == 0) ? 1 : 2;
            int product = codePoint * factor;
            int hash = (product / 36) + (product % 36);
            sum += hash;
        }
        int remainder = sum % 36;
        int checkCodePoint = (36 - remainder) % 36;
        return Optional.of(CHECKSUM_ALPHABET.charAt(checkCodePoint));
    }

    public static Optional<String> extractStateCode(String gstin) {
        String normalized = normalize(gstin);
        if (!isValid(normalized)) {
            return Optional.empty();
        }
        return Optional.of(normalized.substring(0, 2));
    }

    public static Optional<String> extractPan(String gstin) {
        String normalized = normalize(gstin);
        if (!isValid(normalized)) {
            return Optional.empty();
        }
        return Optional.of(normalized.substring(2, 12));
    }

    public static Optional<String> resolveStateName(String stateCode) {
        if (stateCode == null || stateCode.isBlank()) {
            return Optional.empty();
        }
        String code = stateCode.trim();
        if (code.length() == 1 && Character.isDigit(code.charAt(0))) {
            code = "0" + code;
        }
        return Optional.ofNullable(STATE_CODES.get(code));
    }

    public static Optional<String> extractStateName(String gstin) {
        return extractStateCode(gstin).flatMap(GstinValidator::resolveStateName);
    }

    public static GstinDetails inspect(String gstin) {
        String normalized = normalize(gstin);
        boolean formatValid = isValid(normalized);
        if (!formatValid) {
            return new GstinDetails(false, false, normalized, "", "", "", Optional.empty());
        }
        String stateCode = normalized.substring(0, 2);
        String stateName = resolveStateName(stateCode).orElse("");
        String pan = normalized.substring(2, 12);
        Optional<Character> expected = computeCheckDigit(normalized.substring(0, 14));
        boolean checksumValid = expected.isPresent() && expected.get() == normalized.charAt(14);
        return new GstinDetails(true, checksumValid, normalized, stateCode, stateName, pan, expected);
    }

    public static Map<String, String> allStateCodes() {
        return STATE_CODES;
    }
}
