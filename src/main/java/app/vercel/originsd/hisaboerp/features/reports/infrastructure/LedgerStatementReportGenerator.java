package app.vercel.originsd.hisaboerp.features.reports.infrastructure;

import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.IndianCurrencyFormatter;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.database.TransactionManager;
import app.vercel.originsd.hisaboerp.features.accounts.domain.Ledger;
import app.vercel.originsd.hisaboerp.features.accounts.domain.LedgerQueryRepository;
import app.vercel.originsd.hisaboerp.features.reports.domain.DrillDownTarget;
import app.vercel.originsd.hisaboerp.features.reports.domain.FinancialReportGenerator;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportFilter;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportResult;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportRow;
import app.vercel.originsd.hisaboerp.features.reports.domain.ReportType;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Generates Ledger Statement (chronological voucher entries + closing balance) with Voucher drill-down.
 */
public final class LedgerStatementReportGenerator implements FinancialReportGenerator {

    private final LedgerQueryRepository ledgerRepo;
    private final TransactionManager transactionManager;

    public LedgerStatementReportGenerator(
            LedgerQueryRepository ledgerRepo,
            TransactionManager transactionManager
    ) {
        this.ledgerRepo = Objects.requireNonNull(ledgerRepo);
        this.transactionManager = Objects.requireNonNull(transactionManager);
    }

    @Override
    public ReportType getType() {
        return ReportType.LEDGER_STATEMENT;
    }

    @Override
    public ReportResult generate(ReportFilter filter) {
        List<Ledger> all = ledgerRepo.findAllActive();
        if (all.isEmpty()) {
            return new ReportResult(ReportType.LEDGER_STATEMENT, "Ledger Statement", "", List.of(),
                    MoneyUtils.ZERO, MoneyUtils.ZERO, "No ledgers found.");
        }
        Ledger ledger = filter.ledgerId() != null
                ? ledgerRepo.findById(filter.ledgerId()).orElse(all.getFirst())
                : all.getFirst();

        String sql = """
                SELECT v.id AS voucher_id, v.voucher_date, v.voucher_type_code, v.voucher_number,
                       v.narration, ve.entry_type, ve.amount
                FROM voucher_entries ve
                JOIN vouchers v ON v.id = ve.voucher_id
                WHERE ve.ledger_id = ? AND v.status = 'POSTED' AND v.is_optional = 0
                  AND v.voucher_date >= ? AND v.voucher_date <= ?
                ORDER BY v.voucher_date, v.id
                """;

        return transactionManager.executeReadOnly(conn -> {
            List<ReportRow> rows = new ArrayList<>();
            BigDecimal obDr = ledger.openingBalanceType() == DrCr.DR ? ledger.openingBalance() : MoneyUtils.ZERO;
            BigDecimal obCr = ledger.openingBalanceType() == DrCr.CR ? ledger.openingBalance() : MoneyUtils.ZERO;
            if (!MoneyUtils.isZero(ledger.openingBalance())) {
                rows.add(new ReportRow("Opening Balance", ledger.groupName(), obDr, obCr, null, null));
            }

            BigDecimal totalDr = obDr;
            BigDecimal totalCr = obCr;

            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setLong(1, ledger.id());
                ps.setString(2, filter.fromDate().toString());
                ps.setString(3, filter.toDate().toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        DrCr side = DrCr.valueOf(rs.getString("entry_type"));
                        BigDecimal amt = MoneyUtils.of(rs.getString("amount"));
                        BigDecimal dr = side == DrCr.DR ? amt : MoneyUtils.ZERO;
                        BigDecimal cr = side == DrCr.CR ? amt : MoneyUtils.ZERO;
                        totalDr = MoneyUtils.add(totalDr, dr);
                        totalCr = MoneyUtils.add(totalCr, cr);

                        String particulars = rs.getString("voucher_date") + "  #" + rs.getString("voucher_number")
                                + (rs.getString("narration") != null ? " - " + rs.getString("narration") : "");
                        rows.add(new ReportRow(particulars, rs.getString("voucher_type_code"),
                                dr, cr, rs.getLong("voucher_id"), DrillDownTarget.VOUCHER));
                    }
                }
            }

            return new ReportResult(
                    ReportType.LEDGER_STATEMENT,
                    "Ledger Statement: " + ledger.name(),
                    filter.fromDate() + " to " + filter.toDate(),
                    rows,
                    totalDr,
                    totalCr,
                    "Closing Balance: " + IndianCurrencyFormatter.formatWithDrCr(
                            ledger.currentBalance(), ledger.currentBalanceType())
            );
        });
    }
}
