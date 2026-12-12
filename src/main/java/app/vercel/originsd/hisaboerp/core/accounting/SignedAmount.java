package app.vercel.originsd.hisaboerp.core.accounting;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Canonical signed monetary balance value object with strict BigDecimal precision (scale 4 internally).
 * <p>
 * Standard convention across all accounting math:
 * <ul>
 *   <li>Debit (Dr) = Positive (+BigDecimal)</li>
 *   <li>Credit (Cr) = Negative (-BigDecimal)</li>
 * </ul>
 * Presentation formatting ("5,25,000.00 Dr" / "25,000.00 Cr" / "0.00") happens strictly at the UI boundary.
 */
public final class SignedAmount implements Comparable<SignedAmount> {

    public static final SignedAmount ZERO = new SignedAmount(MoneyUtils.ZERO);

    private final BigDecimal signedValue;

    private SignedAmount(BigDecimal signedValue) {
        this.signedValue = MoneyUtils.scaleInternal(signedValue);
    }

    public static SignedAmount ofSigned(BigDecimal signedValue) {
        if (signedValue == null || MoneyUtils.isZero(signedValue)) {
            return ZERO;
        }
        return new SignedAmount(signedValue);
    }

    public static SignedAmount of(BigDecimal magnitude, DrCr side) {
        Objects.requireNonNull(side, "side must not be null");
        BigDecimal abs = MoneyUtils.scaleInternal(magnitude).abs();
        if (MoneyUtils.isZero(abs)) {
            return ZERO;
        }
        return new SignedAmount(side == DrCr.CR ? abs.negate() : abs);
    }

    public static SignedAmount debit(BigDecimal amount) {
        return of(amount, DrCr.DR);
    }

    public static SignedAmount credit(BigDecimal amount) {
        return of(amount, DrCr.CR);
    }

    public SignedAmount add(SignedAmount other) {
        if (other == null || other.isZero()) {
            return this;
        }
        return ofSigned(MoneyUtils.add(this.signedValue, other.signedValue));
    }

    public SignedAmount subtract(SignedAmount other) {
        if (other == null || other.isZero()) {
            return this;
        }
        return ofSigned(MoneyUtils.subtract(this.signedValue, other.signedValue));
    }

    public SignedAmount negate() {
        return isZero() ? ZERO : new SignedAmount(signedValue.negate());
    }

    public BigDecimal signedValue() {
        return signedValue;
    }

    public BigDecimal magnitude() {
        return signedValue.abs();
    }

    public boolean isZero() {
        return MoneyUtils.isZero(signedValue);
    }

    public boolean isDebit() {
        return signedValue.signum() > 0;
    }

    public boolean isCredit() {
        return signedValue.signum() < 0;
    }

    public DrCr side() {
        return signedValue.signum() < 0 ? DrCr.CR : DrCr.DR;
    }

    public DrCr sideOrDefault(DrCr zeroDefault) {
        Objects.requireNonNull(zeroDefault, "zeroDefault must not be null");
        if (signedValue.signum() > 0) {
            return DrCr.DR;
        }
        if (signedValue.signum() < 0) {
            return DrCr.CR;
        }
        return zeroDefault;
    }

    /**
     * Presentation-boundary formatter: returns "0.00" when zero, otherwise "5,25,000.00 Dr" / "25,000.00 Cr".
     */
    public String formatWithDrCrOrZero() {
        if (isZero()) {
            return IndianCurrencyFormatter.format(MoneyUtils.ZERO);
        }
        return IndianCurrencyFormatter.formatWithDrCr(magnitude(), side());
    }

    /**
     * Presentation-boundary formatter always appending Dr/Cr (e.g. "0.00 Dr" when zero).
     */
    public String formatAlwaysWithDrCr(DrCr zeroDefault) {
        return IndianCurrencyFormatter.formatWithDrCr(magnitude(), sideOrDefault(zeroDefault));
    }

    @Override
    public int compareTo(SignedAmount other) {
        return this.signedValue.compareTo(other.signedValue);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof SignedAmount that)) return false;
        return MoneyUtils.equalsMonetary(this.signedValue, that.signedValue);
    }

    @Override
    public int hashCode() {
        return signedValue.stripTrailingZeros().hashCode();
    }

    @Override
    public String toString() {
        return formatWithDrCrOrZero();
    }
}
