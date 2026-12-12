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
 * Generates Cost Centre Summary showing Debit (Expenses), Credit (Income), and Net Surplus/Deficit
 * across all posted voucher cost centre allocations.
 */
public final class CostCentreSummaryReportGenerator implements FinancialReportGenerator {

    private final TransactionManager transactionManager;

    public CostCentreSummaryReportGenerator(TransactionManager transactionManager) {
        this.transactionManager = Objects.requireNonNull(transactionManager);
    }

    @Override
    public ReportType getType() {
        return ReportType.COST_CENTRE_SUMMARY;
    }

    @Override
    public ReportResult generate(ReportFilter filter) {
        String sql = """
                SELECT cc.id, cc.name, cc.category, a.entry_type, a.amount
                FROM voucher_cost_centre_allocations a
                JOIN cost_centres cc ON cc.id = a.cost_centre_id
                JOIN vouchers v ON v.id = a.voucher_id
                WHERE v.status = 'POSTED'
                  AND v.voucher_date >= ?
                  AND v.voucher_date <= ?
                ORDER BY cc.name COLLATE NOCASE
                """;

        return transactionManager.executeReadOnly(conn -> {
            record Acc(long id, String name, String category, BigDecimal dr, BigDecimal cr) {
            }
            var map = new java.util.LinkedHashMap<Long, Acc>();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, filter.fromDate().toString());
                ps.setString(2, filter.toDate().toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        long id = rs.getLong("id");
                        String name = rs.getString("name");
                        String category = rs.getString("category");
                        BigDecimal amt = MoneyUtils.of(rs.getString("amount"));
                        boolean isDr = "DR".equalsIgnoreCase(rs.getString("entry_type"));
                        Acc prev = map.getOrDefault(id, new Acc(id, name, category, MoneyUtils.ZERO, MoneyUtils.ZERO));
                        map.put(id, new Acc(
                                id, name, category,
                                isDr ? MoneyUtils.add(prev.dr(), amt) : prev.dr(),
                                isDr ? prev.cr() : MoneyUtils.add(prev.cr(), amt)
                        ));
                    }
                }
            }

            List<ReportRow> rows = new ArrayList<>();
            BigDecimal totalDr = MoneyUtils.ZERO;
            BigDecimal totalCr = MoneyUtils.ZERO;
            for (Acc a : map.values()) {
                totalDr = MoneyUtils.add(totalDr, a.dr());
                totalCr = MoneyUtils.add(totalCr, a.cr());
                BigDecimal net = MoneyUtils.subtract(a.cr(), a.dr());
                String netLabel = net.signum() >= 0
                        ? "Surplus: ₹ " + IndianCurrencyFormatter.format(net)
                        : "Deficit: ₹ " + IndianCurrencyFormatter.format(net.abs());
                rows.add(new ReportRow(
                        a.name(),
                        a.category() + "  |  " + netLabel,
                        a.dr(),
                        a.cr(),
                        a.id(),
                        null
                ));
            }
            String note = "Cost Centres: " + rows.size()
                    + "  |  Total Dr (Expense): ₹ " + IndianCurrencyFormatter.format(totalDr)
                    + "  |  Total Cr (Income): ₹ " + IndianCurrencyFormatter.format(totalCr);
            return new ReportResult(
                    ReportType.COST_CENTRE_SUMMARY,
                    "Cost Centre Summary",
                    filter.fromDate() + " to " + filter.toDate(),
                    rows,
                    totalDr,
                    totalCr,
                    note
            );
        });
    }
}
