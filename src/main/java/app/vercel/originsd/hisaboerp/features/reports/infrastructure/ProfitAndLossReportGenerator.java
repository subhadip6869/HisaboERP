package app.vercel.originsd.hisaboerp.features.reports.infrastructure;

import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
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
 * Generates Profit & Loss Account aggregating INCOME and EXPENSE groups.
 */
public final class ProfitAndLossReportGenerator implements FinancialReportGenerator {

    private final TransactionManager transactionManager;

    public ProfitAndLossReportGenerator(TransactionManager transactionManager) {
        this.transactionManager = Objects.requireNonNull(transactionManager);
    }

    @Override
    public ReportType getType() {
        return ReportType.PROFIT_AND_LOSS;
    }

    @Override
    public ReportResult generate(ReportFilter filter) {
        String sql = """
                SELECT l.id, l.name, g.name AS group_name, g.nature, l.current_balance, l.current_balance_type
                FROM ledgers l
                JOIN account_groups g ON g.id = l.group_id
                WHERE l.is_active = 1 AND g.nature IN ('INCOME', 'EXPENSE')
                ORDER BY g.nature DESC, g.sort_order, l.name
                """;
        return transactionManager.executeReadOnly(conn -> {
            List<ReportRow> rows = new ArrayList<>();
            BigDecimal totalExpenses = MoneyUtils.ZERO;
            BigDecimal totalIncomes = MoneyUtils.ZERO;

            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    BigDecimal bal = MoneyUtils.of(rs.getString("current_balance"));
                    if (MoneyUtils.isZero(bal)) {
                        continue;
                    }
                    DrCr type = DrCr.valueOf(rs.getString("current_balance_type"));
                    BigDecimal dr = type == DrCr.DR ? bal : MoneyUtils.ZERO;
                    BigDecimal cr = type == DrCr.CR ? bal : MoneyUtils.ZERO;
                    totalExpenses = MoneyUtils.add(totalExpenses, dr);
                    totalIncomes = MoneyUtils.add(totalIncomes, cr);
                    rows.add(new ReportRow(
                            rs.getString("name"),
                            rs.getString("group_name"),
                            dr, cr,
                            rs.getLong("id"),
                            "LEDGER_STATEMENT"
                    ));
                }
            }

            BigDecimal netProfit = MoneyUtils.subtract(totalIncomes, totalExpenses);
            String note = netProfit.signum() >= 0
                    ? "Net Profit: ₹ " + IndianCurrencyFormatter.format(netProfit)
                    : "Net Loss: ₹ " + IndianCurrencyFormatter.format(netProfit.abs());

            return new ReportResult(
                    ReportType.PROFIT_AND_LOSS,
                    "Profit & Loss Account",
                    filter.fromDate() + " to " + filter.toDate(),
                    rows,
                    totalExpenses,
                    totalIncomes,
                    note
            );
        });
    }
}
