package app.vercel.originsd.hisaboerp.features.reports.domain;

import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;

import java.math.BigDecimal;

/**
 * Uniform report row contract supporting Enter drill-down.
 */
public record ReportRow(
        String particulars,
        String category,
        BigDecimal debitAmount,
        BigDecimal creditAmount,
        Long drillDownEntityId,
        DrillDownTarget drillDownTarget
) {
    public ReportRow {
        debitAmount = MoneyUtils.scaleInternal(debitAmount);
        creditAmount = MoneyUtils.scaleInternal(creditAmount);
    }
}
