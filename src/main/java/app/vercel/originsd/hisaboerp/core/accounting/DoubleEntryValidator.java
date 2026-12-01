package app.vercel.originsd.hisaboerp.core.accounting;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/**
 * Enforces strict double-entry accounting invariants using exact BigDecimal arithmetic.
 */
public final class DoubleEntryValidator {

    /**
     * Minimal contract for any debit/credit voucher line validated by this engine.
     */
    public record EntryLine(long ledgerId, DrCr entryType, BigDecimal amount) {
    }

    /**
     * Summary of validated debit and credit totals.
     */
    public record ValidationResult(BigDecimal totalDebit, BigDecimal totalCredit) {
    }

    private DoubleEntryValidator() {
    }

    /**
     * Validates that the voucher contains at least 2 positive lines and that total Debit equals total Credit.
     *
     * @throws AccountingValidationException if any accounting invariant is violated
     */
    public static ValidationResult validate(List<EntryLine> lines) {
        if (lines == null || lines.size() < 2) {
            throw new AccountingValidationException(
                    "Double-entry voucher must contain at least 2 accounting lines (1 Debit and 1 Credit)."
            );
        }

        BigDecimal totalDebit = MoneyUtils.ZERO;
        BigDecimal totalCredit = MoneyUtils.ZERO;

        for (int i = 0; i < lines.size(); i++) {
            EntryLine line = lines.get(i);
            if (line == null) {
                throw new AccountingValidationException("Voucher line " + (i + 1) + " must not be null.");
            }
            if (line.ledgerId() <= 0) {
                throw new AccountingValidationException("Voucher line " + (i + 1) + " must reference a valid ledger.");
            }
            Objects.requireNonNull(line.entryType(), "Entry type (DR/CR) must not be null on line " + (i + 1));

            BigDecimal amount = line.amount();
            if (!MoneyUtils.isPositive(amount)) {
                throw new AccountingValidationException(
                        "Voucher line " + (i + 1) + " amount must be greater than zero."
                );
            }

            BigDecimal scaled = MoneyUtils.scaleInternal(amount);
            if (line.entryType() == DrCr.DR) {
                totalDebit = MoneyUtils.add(totalDebit, scaled);
            } else {
                totalCredit = MoneyUtils.add(totalCredit, scaled);
            }
        }

        if (!MoneyUtils.equalsMonetary(totalDebit, totalCredit)) {
            BigDecimal diff = MoneyUtils.subtract(totalDebit, totalCredit).abs();
            throw new AccountingValidationException(
                    String.format(
                            "Unbalanced voucher: Total Debit (%s) does not equal Total Credit (%s). Difference: %s",
                            IndianCurrencyFormatter.format(totalDebit),
                            IndianCurrencyFormatter.format(totalCredit),
                            IndianCurrencyFormatter.format(diff)
                    )
            );
        }

        return new ValidationResult(totalDebit, totalCredit);
    }
}
