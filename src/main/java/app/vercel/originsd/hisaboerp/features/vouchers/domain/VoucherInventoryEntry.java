package app.vercel.originsd.hisaboerp.features.vouchers.domain;

import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Inventory movement line within Sales, Purchase, Credit Note, Debit Note, or Stock Journal vouchers.
 */
public record VoucherInventoryEntry(
        long id,
        int lineNo,
        long stockItemId,
        String stockItemName,
        Long godownId,
        MovementType movementType,
        BigDecimal quantity,
        BigDecimal rate,
        BigDecimal discountPercent,
        BigDecimal amount,
        String hsnSacCode,
        BigDecimal gstRate,
        BigDecimal cgstAmount,
        BigDecimal sgstAmount,
        BigDecimal igstAmount
) {
    public enum MovementType {
        IN, OUT
    }

    public VoucherInventoryEntry {
        if (stockItemId <= 0) {
            throw new IllegalArgumentException("stockItemId must be positive");
        }
        Objects.requireNonNull(movementType, "movementType must not be null");
        quantity = MoneyUtils.scaleInternal(quantity);
        rate = MoneyUtils.scaleInternal(rate);
        discountPercent = MoneyUtils.scaleInternal(discountPercent);
        amount = MoneyUtils.scaleInternal(amount);
        gstRate = MoneyUtils.scaleInternal(gstRate);
        cgstAmount = MoneyUtils.scaleInternal(cgstAmount);
        sgstAmount = MoneyUtils.scaleInternal(sgstAmount);
        igstAmount = MoneyUtils.scaleInternal(igstAmount);
    }
}
