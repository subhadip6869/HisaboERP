package app.vercel.originsd.hisaboerp.features.vouchers.domain;

import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Rich invoice line supporting Item Invoice rows (with Primary/Alternate unit tracking),
 * Service/Accounting Invoice rows, and additional charges with exact BigDecimal GST + Cess breakdown.
 */
public record VoucherItemLine(
        long id,
        int lineNo,
        LineKind lineKind,
        Long stockItemId,
        String itemName,
        Long ledgerId,
        String ledgerName,
        Long godownId,
        String godownName,
        String hsnSacCode,
        BigDecimal quantity,
        String unitSymbol,
        BigDecimal rate,
        BigDecimal discountPercent,
        BigDecimal taxableAmount,
        BigDecimal gstRate,
        BigDecimal cgstAmount,
        BigDecimal sgstAmount,
        BigDecimal igstAmount,
        BigDecimal cessAmount,
        BigDecimal totalAmount,
        Long billedUnitId,
        BigDecimal billedQty,
        BigDecimal baseQty
) {
    public enum LineKind {
        ITEM, SERVICE, CHARGE
    }

    public VoucherItemLine(
            long id,
            int lineNo,
            LineKind lineKind,
            Long stockItemId,
            String itemName,
            Long ledgerId,
            String ledgerName,
            Long godownId,
            String godownName,
            String hsnSacCode,
            BigDecimal quantity,
            String unitSymbol,
            BigDecimal rate,
            BigDecimal discountPercent,
            BigDecimal taxableAmount,
            BigDecimal gstRate,
            BigDecimal cgstAmount,
            BigDecimal sgstAmount,
            BigDecimal igstAmount,
            BigDecimal cessAmount,
            BigDecimal totalAmount
    ) {
        this(
                id, lineNo, lineKind, stockItemId, itemName, ledgerId, ledgerName,
                godownId, godownName, hsnSacCode, quantity, unitSymbol, rate,
                discountPercent, taxableAmount, gstRate, cgstAmount, sgstAmount,
                igstAmount, cessAmount, totalAmount,
                null, quantity, quantity
        );
    }

    public VoucherItemLine {
        Objects.requireNonNull(lineKind, "lineKind must not be null");
        quantity = MoneyUtils.scaleInternal(quantity);
        rate = MoneyUtils.scaleInternal(rate);
        discountPercent = MoneyUtils.scaleInternal(discountPercent);
        taxableAmount = MoneyUtils.scaleInternal(taxableAmount);
        gstRate = MoneyUtils.scaleInternal(gstRate);
        cgstAmount = MoneyUtils.scaleInternal(cgstAmount);
        sgstAmount = MoneyUtils.scaleInternal(sgstAmount);
        igstAmount = MoneyUtils.scaleInternal(igstAmount);
        cessAmount = MoneyUtils.scaleInternal(cessAmount);
        totalAmount = MoneyUtils.scaleInternal(totalAmount);
        billedQty = MoneyUtils.isPositive(billedQty) ? MoneyUtils.scaleInternal(billedQty) : quantity;
        baseQty = MoneyUtils.isPositive(baseQty) ? MoneyUtils.scaleInternal(baseQty) : quantity;
    }
}
