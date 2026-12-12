package app.vercel.originsd.hisaboerp.features.vouchers.application;

import app.vercel.originsd.hisaboerp.core.accounting.AccountingValidationException;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.features.vouchers.domain.VoucherItemLine;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure BigDecimal Indian GST split calculator:
 * Intra-state (company state == place of supply) -> 50% CGST + 50% SGST.
 * Inter-state (company state != place of supply) -> 100% IGST.
 * Supports line-level discount %, multi-slab invoice aggregation, and GSTIN state resolution.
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

    public record LineTaxResult(
            boolean intraState,
            BigDecimal grossAmount,
            BigDecimal discountAmount,
            BigDecimal taxableValue,
            BigDecimal gstRate,
            BigDecimal cgstAmount,
            BigDecimal sgstAmount,
            BigDecimal igstAmount,
            BigDecimal totalAmount
    ) {
    }

    public record InvoiceTaxSummary(
            boolean intraState,
            BigDecimal totalTaxable,
            BigDecimal totalCgst,
            BigDecimal totalSgst,
            BigDecimal totalIgst,
            BigDecimal totalCess,
            BigDecimal additionalChargesTotal,
            BigDecimal roundOffAmount,
            BigDecimal grandTotal,
            Map<BigDecimal, GstSplit> slabBreakdown
    ) {
    }

    private static final BigDecimal TWO = new BigDecimal("2");
    private static final BigDecimal HUNDRED = new BigDecimal("100");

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

        boolean intraState = isIntraState(companyStateCode, placeOfSupplyStateCode);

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

    public static boolean isIntraState(String companyStateCode, String placeOfSupplyStateCode) {
        return placeOfSupplyStateCode == null
                || placeOfSupplyStateCode.isBlank()
                || companyStateCode == null
                || companyStateCode.isBlank()
                || companyStateCode.trim().equals(placeOfSupplyStateCode.trim());
    }

    /**
     * Resolves 2-digit GST State Code from explicit POS, Party GSTIN prefix, Party State Code, or Company fallback.
     */
    public static String resolvePlaceOfSupplyStateCode(
            String companyStateCode,
            String partyGstin,
            String partyStateCode,
            String explicitPos
    ) {
        if (explicitPos != null && !explicitPos.isBlank()) {
            return explicitPos.trim();
        }
        if (partyGstin != null && partyGstin.trim().length() >= 2
                && Character.isDigit(partyGstin.trim().charAt(0))
                && Character.isDigit(partyGstin.trim().charAt(1))) {
            return partyGstin.trim().substring(0, 2);
        }
        if (partyStateCode != null && !partyStateCode.isBlank()) {
            return partyStateCode.trim();
        }
        return companyStateCode != null ? companyStateCode.trim() : "";
    }

    /**
     * Computes line-item gross, discount, taxable value, and CGST/SGST or IGST split in scale 4 BigDecimal.
     */
    public static LineTaxResult calculateLine(
            BigDecimal quantity,
            BigDecimal rate,
            BigDecimal discountPercent,
            BigDecimal gstRatePercent,
            String companyStateCode,
            String placeOfSupplyStateCode
    ) {
        BigDecimal qty = MoneyUtils.scaleInternal(quantity);
        BigDecimal unitRate = MoneyUtils.scaleInternal(rate);
        BigDecimal discPct = MoneyUtils.scaleInternal(discountPercent);
        BigDecimal gstRate = MoneyUtils.scaleInternal(gstRatePercent);

        if (MoneyUtils.isNegative(qty) || MoneyUtils.isNegative(unitRate)) {
            throw new AccountingValidationException("Quantity and rate cannot be negative.");
        }
        if (MoneyUtils.isNegative(discPct) || discPct.compareTo(HUNDRED) > 0) {
            throw new AccountingValidationException("Discount % must be between 0 and 100.");
        }
        if (MoneyUtils.isNegative(gstRate)) {
            throw new AccountingValidationException("GST rate cannot be negative.");
        }

        BigDecimal gross = MoneyUtils.multiply(qty, unitRate);
        BigDecimal discount = MoneyUtils.percentage(gross, discPct);
        BigDecimal taxable = MoneyUtils.subtract(gross, discount);
        GstSplit split = calculate(taxable, gstRate, companyStateCode, placeOfSupplyStateCode);

        return new LineTaxResult(
                split.intraState(),
                gross,
                discount,
                taxable,
                gstRate,
                split.cgstAmount(),
                split.sgstAmount(),
                split.igstAmount(),
                split.invoiceTotal()
        );
    }

    /**
     * Aggregates multi-slab invoice lines, additional charges, and optional round-off into an invoice summary.
     */
    public static InvoiceTaxSummary calculateInvoiceSummary(
            List<VoucherItemLine> lines,
            BigDecimal roundOffAmount,
            String companyStateCode,
            String placeOfSupplyStateCode
    ) {
        boolean intra = isIntraState(companyStateCode, placeOfSupplyStateCode);
        BigDecimal totalTaxable = MoneyUtils.ZERO;
        BigDecimal totalCgst = MoneyUtils.ZERO;
        BigDecimal totalSgst = MoneyUtils.ZERO;
        BigDecimal totalIgst = MoneyUtils.ZERO;
        BigDecimal totalCess = MoneyUtils.ZERO;
        BigDecimal chargesTotal = MoneyUtils.ZERO;

        Map<BigDecimal, BigDecimal> taxableByRate = new LinkedHashMap<>();

        if (lines != null) {
            for (VoucherItemLine line : lines) {
                if (line == null) {
                    continue;
                }
                if (line.lineKind() == VoucherItemLine.LineKind.CHARGE) {
                    chargesTotal = MoneyUtils.add(chargesTotal, line.taxableAmount());
                    totalCgst = MoneyUtils.add(totalCgst, line.cgstAmount());
                    totalSgst = MoneyUtils.add(totalSgst, line.sgstAmount());
                    totalIgst = MoneyUtils.add(totalIgst, line.igstAmount());
                    totalCess = MoneyUtils.add(totalCess, line.cessAmount());
                    continue;
                }
                totalTaxable = MoneyUtils.add(totalTaxable, line.taxableAmount());
                totalCgst = MoneyUtils.add(totalCgst, line.cgstAmount());
                totalSgst = MoneyUtils.add(totalSgst, line.sgstAmount());
                totalIgst = MoneyUtils.add(totalIgst, line.igstAmount());
                totalCess = MoneyUtils.add(totalCess, line.cessAmount());

                BigDecimal rate = MoneyUtils.scaleInternal(line.gstRate());
                taxableByRate.merge(rate, line.taxableAmount(), MoneyUtils::add);
            }
        }

        Map<BigDecimal, GstSplit> slabBreakdown = new LinkedHashMap<>();
        for (Map.Entry<BigDecimal, BigDecimal> entry : taxableByRate.entrySet()) {
            slabBreakdown.put(entry.getKey(),
                    calculate(entry.getValue(), entry.getKey(), companyStateCode, placeOfSupplyStateCode));
        }

        BigDecimal roundOff = roundOffAmount == null ? MoneyUtils.ZERO : MoneyUtils.scaleInternal(roundOffAmount);
        BigDecimal grandTotal = MoneyUtils.add(totalTaxable, chargesTotal);
        grandTotal = MoneyUtils.add(grandTotal, totalCgst);
        grandTotal = MoneyUtils.add(grandTotal, totalSgst);
        grandTotal = MoneyUtils.add(grandTotal, totalIgst);
        grandTotal = MoneyUtils.add(grandTotal, totalCess);
        grandTotal = MoneyUtils.add(grandTotal, roundOff);

        return new InvoiceTaxSummary(
                intra,
                totalTaxable,
                totalCgst,
                totalSgst,
                totalIgst,
                totalCess,
                chargesTotal,
                roundOff,
                grandTotal,
                Map.copyOf(slabBreakdown)
        );
    }
}
