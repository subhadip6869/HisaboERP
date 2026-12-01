package app.vercel.originsd.hisaboerp.features.reports.infrastructure;

import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import app.vercel.originsd.hisaboerp.features.accounts.domain.LedgerQueryRepository;
import app.vercel.originsd.hisaboerp.features.reports.domain.DrillDownTarget;
import app.vercel.originsd.hisaboerp.features.reports.domain.FinancialReportGenerator;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportFilter;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportResult;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportRow;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportType;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Generates Trial Balance from active ledger closing balances with drill-down to Ledger Statement.
 */
public final class TrialBalanceReportGenerator implements FinancialReportGenerator {

    private final LedgerQueryRepository ledgerRepo;

    public TrialBalanceReportGenerator(LedgerQueryRepository ledgerRepo) {
        this.ledgerRepo = Objects.requireNonNull(ledgerRepo);
    }

    @Override
    public ReportType getType() {
        return ReportType.TRIAL_BALANCE;
    }

    @Override
    public ReportResult generate(ReportFilter filter) {
        List<Ledger> ledgers = ledgerRepo.findAllActive();
        List<ReportRow> rows = new ArrayList<>();
        BigDecimal totalDr = MoneyUtils.ZERO;
        BigDecimal totalCr = MoneyUtils.ZERO;

        for (Ledger l : ledgers) {
            if (MoneyUtils.isZero(l.currentBalance())) {
                continue;
            }
            BigDecimal dr = l.currentBalanceType() == DrCr.DR ? l.currentBalance() : MoneyUtils.ZERO;
            BigDecimal cr = l.currentBalanceType() == DrCr.CR ? l.currentBalance() : MoneyUtils.ZERO;
            totalDr = MoneyUtils.add(totalDr, dr);
            totalCr = MoneyUtils.add(totalCr, cr);
            rows.add(new ReportRow(l.name(), l.groupName(), dr, cr, l.id(), DrillDownTarget.LEDGER_STATEMENT));
        }

        BigDecimal diff = MoneyUtils.subtract(totalDr, totalCr).abs();
        String note = MoneyUtils.isZero(diff)
                ? "Trial Balance is tallied."
                : "Difference in Opening/Closing: ₹ " + diff.toPlainString();

        return new ReportResult(
                ReportType.TRIAL_BALANCE,
                "Trial Balance",
                filter.fromDate() + " to " + filter.toDate(),
                rows,
                totalDr,
                totalCr,
                note
        );
    }
}
