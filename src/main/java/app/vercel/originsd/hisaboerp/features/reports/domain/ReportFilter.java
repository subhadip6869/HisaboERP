package app.vercel.originsd.hisaboerp.features.reports.domain;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Uniform filter contract for all FinancialReportGenerator implementations (LSP).
 */
public record ReportFilter(
        LocalDate fromDate,
        LocalDate toDate,
        Long ledgerId,
        boolean detailed
) {
    public ReportFilter {
        Objects.requireNonNull(fromDate, "fromDate must not be null");
        Objects.requireNonNull(toDate, "toDate must not be null");
    }
}
