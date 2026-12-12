package app.vercel.originsd.hisaboerp.features.reports.domain;

import app.vercel.originsd.hisaboerp.core.events.DomainEvent;

import java.time.LocalDate;

/**
 * Domain event published when drilling down from a summary report (e.g. Trial Balance)
 * into a detailed report view (e.g. Ledger Statement) so NavigationManager can push onto history.
 */
public record OpenReportDrillDownEvent(
        ReportType reportType,
        Long ledgerId,
        LocalDate fromDate,
        LocalDate toDate
) implements DomainEvent {
}
