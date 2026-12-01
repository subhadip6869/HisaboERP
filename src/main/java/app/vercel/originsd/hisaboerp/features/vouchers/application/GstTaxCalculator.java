package app.vercel.originsd.hisaboerp.features.vouchers.application;

import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;

import java.math.BigDecimal;

/**
 * Pure BigDecimal Indian GST split calculator:
 * Intra-state (company state == place of supply) -> 50% CGST + 50% SGST.
 * Inter-state (company state != place of supply) -> 100% IGST.
 */
public final class GstTaxCalculator {

    public record GstSplit(
            boolean intraState,
            BigDecimal taxableValue,
            BigDecimal totalTax,
            BigDecimal cgstAmount,
            BigDecimal sgstAmount,
            BigDecimal igstAmount,
            BigDecimal invoiceTotal
    ) {
    }

    private static final BigDecimal TWO = new BigDecimal("2");

    private GstTaxCalculator() {
    }

    public static GstSplit calculate(
            BigDecimal taxableValue,
            BigDecimal gstRatePercent,
            String companyStateCode,
            String placeOfSupplyStateCode
    ) {
        BigDecimal taxable = MoneyUtils.scaleInternal(taxableValue);
        BigDecimal rate = MoneyUtils.scaleInternal(gstRatePercent);

        boolean intraState = placeOfSupplyStateCode == null
                || placeOfSupplyStateCode.isBlank()
                || companyStateCode == null
                || companyStateCode.isBlank()
                || companyStateCode.trim().equals(placeOfSupplyStateCode.trim());

        BigDecimal totalTax = MoneyUtils.percentage(taxable, rate);
        BigDecimal cgst = MoneyUtils.ZERO;
        BigDecimal sgst = MoneyUtils.ZERO;
        BigDecimal igst = MoneyUtils.ZERO;

        if (intraState) {
            cgst = MoneyUtils.divide(totalTax, TWO);
            sgst = MoneyUtils.subtract(totalTax, cgst);
        } else {
            igst = totalTax;
        }

        BigDecimal invoiceTotal = MoneyUtils.add(taxable, totalTax);
        return new GstSplit(intraState, taxable, totalTax, cgst, sgst, igst, invoiceTotal);
    }
}
