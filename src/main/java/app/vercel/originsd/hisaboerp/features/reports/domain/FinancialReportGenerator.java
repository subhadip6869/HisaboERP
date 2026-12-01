package app.vercel.originsd.hisaboerp.features.reports.domain;

/**
 * Liskov-Substitutable contract for all financial and statutory report generators.
 */
public interface FinancialReportGenerator {

    ReportType getType();

    ReportResult generate(ReportFilter filter);
}
