package app.vercel.originsd.hisaboerp.features.vouchers.domain;

import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Rich invoice line supporting Item Invoice rows, Service/Accounting Invoice rows,
 * and additional charges (Freight, Packing, Round-Off) with exact BigDecimal GST breakdown.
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
        BigDecimal totalAmount
) {
    public enum LineKind {
        ITEM, SERVICE, CHARGE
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
    }
}
