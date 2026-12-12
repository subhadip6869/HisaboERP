package app.vercel.originsd.hisaboerp.features.statutory.domain;

import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;

import java.math.BigDecimal;

/**
 * Persisted TDS deduction record linked to a posted voucher.
 */
public record VoucherTdsEntry(
        long id,
        long voucherId,
        long partyLedgerId,
        long tdsLedgerId,
        long tdsSectionId,
        String sectionCode,
        String partyPan,
        BigDecimal grossAmount,
        BigDecimal appliedRate,
        BigDecimal tdsAmount,
        boolean panMissing206aa,
        boolean challanPaid
) {
    public VoucherTdsEntry {
        grossAmount = MoneyUtils.scaleInternal(grossAmount);
        appliedRate = MoneyUtils.scaleInternal(appliedRate);
        tdsAmount = MoneyUtils.scaleInternal(tdsAmount);
    }
}
