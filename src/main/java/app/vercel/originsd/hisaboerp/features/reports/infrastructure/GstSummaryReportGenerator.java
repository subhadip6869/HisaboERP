package app.vercel.originsd.hisaboerp.features.reports.infrastructure;

import app.vercel.originsd.hisaboerp.core.accounting.IndianCurrencyFormatter;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.database.TransactionManager;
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
 * Generates GSTR-1 (Outward Supplies) and GSTR-3B (Tax Liability & ITC Summary) reports.
 */
public final class GstSummaryReportGenerator implements FinancialReportGenerator {

    private final ReportType reportType;
    private final TransactionManager transactionManager;

    public GstSummaryReportGenerator(ReportType reportType, TransactionManager transactionManager) {
        if (reportType != ReportType.GSTR_1 && reportType != ReportType.GSTR_3B) {
            throw new IllegalArgumentException("Expected GSTR_1 or GSTR_3B");
        }
        this.reportType = reportType;
        this.transactionManager = Objects.requireNonNull(transactionManager);
    }

    @Override
    public ReportType getType() {
        return reportType;
    }

    @Override
    public ReportResult generate(ReportFilter filter) {
        String voucherTypes = reportType == ReportType.GSTR_1
                ? "('SALES', 'CREDIT_NOTE')"
                : "('SALES', 'PURCHASE', 'CREDIT_NOTE', 'DEBIT_NOTE')";

        String sql = """
                SELECT v.id, v.voucher_date, v.voucher_number, v.voucher_type_code,
                       v.place_of_supply_state_code, v.total_amount
                FROM vouchers v
                WHERE v.status = 'POSTED' AND v.is_optional = 0 AND v.voucher_type_code IN """ + voucherTypes + """
                  AND v.voucher_date >= ? AND v.voucher_date <= ?
                ORDER BY v.voucher_date, v.id
                """;

        return transactionManager.executeReadOnly(conn -> {
            List<ReportRow> rows = new ArrayList<>();
            BigDecimal outwardTotal = MoneyUtils.ZERO;
            BigDecimal inwardTotal = MoneyUtils.ZERO;

            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, filter.fromDate().toString());
                ps.setString(2, filter.toDate().toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String type = rs.getString("voucher_type_code");
                        BigDecimal amt = MoneyUtils.of(rs.getString("total_amount"));
                        boolean isOutward = "SALES".equals(type) || "CREDIT_NOTE".equals(type);
                        BigDecimal dr = isOutward ? MoneyUtils.ZERO : amt;
                        BigDecimal cr = isOutward ? amt : MoneyUtils.ZERO;
                        outwardTotal = MoneyUtils.add(outwardTotal, cr);
                        inwardTotal = MoneyUtils.add(inwardTotal, dr);

                        String pos = rs.getString("place_of_supply_state_code");
                        rows.add(new ReportRow(
                                rs.getString("voucher_date") + "  #" + rs.getString("voucher_number"),
                                type + (pos != null ? " (POS: " + pos + ")" : ""),
                                dr, cr,
                                rs.getLong("id"),
                                DrillDownTarget.VOUCHER
                        ));
                    }
                }
            }

            return new ReportResult(
                    reportType,
                    reportType.getTitle(),
                    filter.fromDate() + " to " + filter.toDate(),
                    rows,
                    inwardTotal,
                    outwardTotal,
                    "Outward: ₹ " + IndianCurrencyFormatter.format(outwardTotal)
                            + "  |  Inward: ₹ " + IndianCurrencyFormatter.format(inwardTotal)
            );
        });
    }
}
