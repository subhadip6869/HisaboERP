package app.vercel.originsd.hisaboerp.features.company.domain;

import java.nio.file.Path;
import java.time.LocalDate;

/**
 * Lightweight descriptor for a discovered local company folder (e.g. 10000/company.hisabo).
 */
public record CompanySummary(
        String companyCode,
        String name,
        LocalDate financialYearStart,
        String stateName,
        String gstin,
        Path companyDirectory,
        Path databaseFile
) {
}
