package app.vercel.originsd.hisaboerp.features.reports.domain;

import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/**
 * Uniform output contract returned by every FinancialReportGenerator (LSP).
 */
public record ReportResult(
        ReportType type,
        String title,
        String periodLabel,
        List<ReportRow> rows,
        BigDecimal totalDebit,
        BigDecimal totalCredit,
        String summaryNote
) {
    public ReportResult {
        Objects.requireNonNull(type, "type must not be null");
        rows = rows == null ? List.of() : List.copyOf(rows);
        totalDebit = MoneyUtils.scaleInternal(totalDebit);
        totalCredit = MoneyUtils.scaleInternal(totalCredit);
    }
}
