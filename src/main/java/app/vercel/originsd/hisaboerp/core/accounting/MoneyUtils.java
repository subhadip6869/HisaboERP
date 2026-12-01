package app.vercel.originsd.hisaboerp.core.accounting;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Exact BigDecimal financial math utilities.
 * All internal calculations use scale 4 and RoundingMode.HALF_UP.
 */
public final class MoneyUtils {

    public static final int INTERNAL_SCALE = 4;
    public static final int DISPLAY_SCALE = 2;
    public static final RoundingMode ROUNDING_MODE = RoundingMode.HALF_UP;
    public static final BigDecimal ZERO = BigDecimal.ZERO.setScale(INTERNAL_SCALE, ROUNDING_MODE);
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private MoneyUtils() {
    }

    public static BigDecimal of(String amount) {
        if (amount == null || amount.isBlank()) {
            return ZERO;
        }
        return new BigDecimal(amount.trim()).setScale(INTERNAL_SCALE, ROUNDING_MODE);
    }

    public static BigDecimal of(BigDecimal amount) {
        if (amount == null) {
            return ZERO;
        }
        return amount.setScale(INTERNAL_SCALE, ROUNDING_MODE);
    }

    public static BigDecimal scaleInternal(BigDecimal amount) {
        return of(amount);
    }

    public static BigDecimal scaleDisplay(BigDecimal amount) {
        if (amount == null) {
            return BigDecimal.ZERO.setScale(DISPLAY_SCALE, ROUNDING_MODE);
        }
        return amount.setScale(DISPLAY_SCALE, ROUNDING_MODE);
    }

    public static BigDecimal add(BigDecimal a, BigDecimal b) {
        return of(a).add(of(b)).setScale(INTERNAL_SCALE, ROUNDING_MODE);
    }

    public static BigDecimal subtract(BigDecimal a, BigDecimal b) {
        return of(a).subtract(of(b)).setScale(INTERNAL_SCALE, ROUNDING_MODE);
    }

    public static BigDecimal multiply(BigDecimal a, BigDecimal b) {
        return of(a).multiply(of(b)).setScale(INTERNAL_SCALE, ROUNDING_MODE);
    }

    public static BigDecimal divide(BigDecimal dividend, BigDecimal divisor) {
        Objects.requireNonNull(divisor, "divisor must not be null");
        BigDecimal scaledDivisor = of(divisor);
        if (scaledDivisor.compareTo(BigDecimal.ZERO) == 0) {
            throw new ArithmeticException("Division by zero in monetary calculation");
        }
        return of(dividend).divide(scaledDivisor, INTERNAL_SCALE, ROUNDING_MODE);
    }

    public static BigDecimal percentage(BigDecimal amount, BigDecimal ratePercent) {
        if (amount == null || ratePercent == null) {
            return ZERO;
        }
        return of(amount)
                .multiply(of(ratePercent))
                .divide(HUNDRED, INTERNAL_SCALE, ROUNDING_MODE);
    }

    public static boolean isZero(BigDecimal amount) {
        return of(amount).compareTo(BigDecimal.ZERO) == 0;
    }

    public static boolean isPositive(BigDecimal amount) {
        return amount != null && amount.compareTo(BigDecimal.ZERO) > 0;
    }

    public static boolean isNegative(BigDecimal amount) {
        return amount != null && amount.compareTo(BigDecimal.ZERO) < 0;
    }

    public static boolean equalsMonetary(BigDecimal a, BigDecimal b) {
        return of(a).compareTo(of(b)) == 0;
    }

    public static String toDbString(BigDecimal amount) {
        return of(amount).toPlainString();
    }
}
