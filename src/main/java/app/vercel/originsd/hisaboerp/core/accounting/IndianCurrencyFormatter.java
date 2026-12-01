package app.vercel.originsd.hisaboerp.core.accounting;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Formats monetary values in the Indian Numbering System (e.g., 12,34,567.00).
 */
public final class IndianCurrencyFormatter {

    private static final String RUPEE_SYMBOL = "₹ ";

    private IndianCurrencyFormatter() {
    }

    /**
     * Formats an amount using Indian grouping without currency symbol (e.g. "12,34,567.00").
     */
    public static String format(BigDecimal amount) {
        BigDecimal scaled = MoneyUtils.scaleDisplay(amount);
        boolean negative = scaled.signum() < 0;
        String plain = scaled.abs().toPlainString();

        int dotIndex = plain.indexOf('.');
        String integerPart = dotIndex >= 0 ? plain.substring(0, dotIndex) : plain;
        String decimalPart = dotIndex >= 0 ? plain.substring(dotIndex) : ".00";

        String grouped = groupIndian(integerPart);
        return (negative ? "-" : "") + grouped + decimalPart;
    }

    /**
     * Formats an amount with the Indian Rupee symbol (e.g. "₹ 12,34,567.00").
     */
    public static String formatWithSymbol(BigDecimal amount) {
        BigDecimal scaled = MoneyUtils.scaleDisplay(amount);
        boolean negative = scaled.signum() < 0;
        String formattedAbs = format(scaled.abs());
        return (negative ? "-" : "") + RUPEE_SYMBOL + formattedAbs;
    }

    /**
     * Formats an amount with Dr/Cr indicator (e.g. "12,34,567.00 Dr").
     */
    public static String formatWithDrCr(BigDecimal amount, DrCr type) {
        Objects.requireNonNull(type, "type must not be null");
        return format(MoneyUtils.scaleDisplay(amount).abs()) + " " + type.getLabel();
    }

    private static String groupIndian(String digits) {
        int len = digits.length();
        if (len <= 3) {
            return digits;
        }
        String lastThree = digits.substring(len - 3);
        String remaining = digits.substring(0, len - 3);

        StringBuilder sb = new StringBuilder();
        int remLen = remaining.length();
        for (int i = 0; i < remLen; i++) {
            if (i > 0 && (remLen - i) % 2 == 0) {
                sb.append(',');
            }
            sb.append(remaining.charAt(i));
        }
        sb.append(',').append(lastThree);
        return sb.toString();
    }
}
