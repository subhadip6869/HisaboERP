package app.vercel.originsd.hisaboerp.features.vouchers.domain;

import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Represents an unpaid/partially-paid New Ref or Advance bill eligible for Against Ref settlement.
 */
public record PendingBill(
        long billAllocationId,
        long voucherId,
        long ledgerId,
        String billName,
        LocalDate billDate,
        LocalDate dueDate,
        DrCr originalSide,
        BigDecimal originalAmount,
        BigDecimal pendingAmount
) {
    public PendingBill {
        Objects.requireNonNull(billName, "billName must not be null");
        Objects.requireNonNull(originalSide, "originalSide must not be null");
        originalAmount = MoneyUtils.scaleInternal(originalAmount);
        pendingAmount = MoneyUtils.scaleInternal(pendingAmount);
    }
}
