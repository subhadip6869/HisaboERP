package app.vercel.originsd.hisaboerp.features.reports.infrastructure;

import app.vercel.originsd.hisaboerp.core.accounting.IndianCurrencyFormatter;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.database.TransactionManager;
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
 * Generates TDS Payable &amp; Challan Summary listing section-wise deductee PAN, gross amount,
 * TDS deducted, and Section 206AA missing-PAN flags from posted vouchers.
 */
public final class TdsSummaryReportGenerator implements FinancialReportGenerator {

    private final TransactionManager transactionManager;

    public TdsSummaryReportGenerator(TransactionManager transactionManager) {
        this.transactionManager = Objects.requireNonNull(transactionManager);
    }

    @Override
    public ReportType getType() {
        return ReportType.TDS_PAYABLE_SUMMARY;
    }

    @Override
    public ReportResult generate(ReportFilter filter) {
        String sql = """
                SELECT t.section_code, l.name AS party_name, t.party_pan,
                       t.gross_amount, t.applied_rate, t.tds_amount,
                       t.pan_missing_206aa, t.challan_paid,
                       v.voucher_number, v.voucher_date
                FROM voucher_tds_entries t
                JOIN vouchers v ON v.id = t.voucher_id
                JOIN ledgers l ON l.id = t.party_ledger_id
                WHERE v.status = 'POSTED'
                  AND v.voucher_date >= ?
                  AND v.voucher_date <= ?
                ORDER BY t.section_code, v.voucher_date
                """;

        return transactionManager.executeReadOnly(conn -> {
            List<ReportRow> rows = new ArrayList<>();
            BigDecimal totalGross = MoneyUtils.ZERO;
            BigDecimal totalTds = MoneyUtils.ZERO;
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, filter.fromDate().toString());
                ps.setString(2, filter.toDate().toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String sec = rs.getString("section_code");
                        String party = rs.getString("party_name");
                        String pan = rs.getString("party_pan");
                        BigDecimal gross = MoneyUtils.of(rs.getString("gross_amount"));
                        BigDecimal rate = MoneyUtils.of(rs.getString("applied_rate"));
                        BigDecimal tds = MoneyUtils.of(rs.getString("tds_amount"));
                        boolean missing206 = rs.getInt("pan_missing_206aa") == 1;
                        boolean paid = rs.getInt("challan_paid") == 1;

                        totalGross = MoneyUtils.add(totalGross, gross);
                        totalTds = MoneyUtils.add(totalTds, tds);

                        String panLabel = missing206 ? "PAN Missing [206AA 20%]" : (pan == null ? "-" : pan);
                        String meta = "Sec " + sec + " @ " + MoneyUtils.scaleDisplay(rate) + "%  |  "
                                + panLabel + "  |  " + (paid ? "Challan Paid" : "Payable");
                        rows.add(new ReportRow(
                                party + " (" + rs.getString("voucher_number") + ")",
                                meta,
                                gross,
                                tds,
                                null,
                                null
                        ));
                    }
                }
            }
            String note = "TDS Entries: " + rows.size()
                    + "  |  Gross: ₹ " + IndianCurrencyFormatter.format(totalGross)
                    + "  |  TDS Deducted: ₹ " + IndianCurrencyFormatter.format(totalTds);
            return new ReportResult(
                    ReportType.TDS_PAYABLE_SUMMARY,
                    "TDS Payable & Challan Summary",
                    filter.fromDate() + " to " + filter.toDate(),
                    rows,
                    totalGross,
                    totalTds,
                    note
            );
        });
    }
}
