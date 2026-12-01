package app.vercel.originsd.hisaboerp.features.reports.application;

import app.vercel.originsd.hisaboerp.features.reports.domain.FinancialReportGenerator;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportFilter;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportResult;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportType;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Dispatches report generation uniformly via Liskov-Substitutable FinancialReportGenerator instances.
 */
public final class ReportService {

    private final Map<ReportType, FinancialReportGenerator> generators = new EnumMap<>(ReportType.class);

    public ReportService(List<FinancialReportGenerator> generatorList) {
        for (FinancialReportGenerator generator : generatorList) {
            generators.put(generator.getType(), generator);
        }
    }

    public ReportResult generate(ReportType type, ReportFilter filter) {
        FinancialReportGenerator generator = generators.get(type);
        if (generator == null) {
            throw new IllegalArgumentException("No report generator registered for " + type);
        }
        return generator.generate(filter);
    }
}
