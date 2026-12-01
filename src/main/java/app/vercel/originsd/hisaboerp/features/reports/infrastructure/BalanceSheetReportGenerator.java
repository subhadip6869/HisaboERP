package app.vercel.originsd.hisaboerp.features.reports.infrastructure;

import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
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
 * Generates Balance Sheet aggregating ASSET and LIABILITY groups plus Net Profit/Loss.
 */
public final class BalanceSheetReportGenerator implements FinancialReportGenerator {

    private final TransactionManager transactionManager;
    private final ProfitAndLossReportGenerator pnlGenerator;

    public BalanceSheetReportGenerator(
            TransactionManager transactionManager,
            ProfitAndLossReportGenerator pnlGenerator
    ) {
        this.transactionManager = Objects.requireNonNull(transactionManager);
        this.pnlGenerator = Objects.requireNonNull(pnlGenerator);
    }

    @Override
    public ReportType getType() {
        return ReportType.BALANCE_SHEET;
    }

    @Override
    public ReportResult generate(ReportFilter filter) {
        String sql = """
                SELECT l.id, l.name, g.name AS group_name, g.nature, l.current_balance, l.current_balance_type
                FROM ledgers l
                JOIN account_groups g ON g.id = l.group_id
                WHERE l.is_active = 1 AND g.nature IN ('ASSET', 'LIABILITY')
                ORDER BY g.nature, g.sort_order, l.name
                """;
        BigDecimal netProfit = pnlGenerator.computeNetProfit(filter);

        return transactionManager.executeReadOnly(conn -> {
            List<ReportRow> rows = new ArrayList<>();
            BigDecimal totalAssetsDr = MoneyUtils.ZERO;
            BigDecimal totalLiabilitiesCr = MoneyUtils.ZERO;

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
                    totalAssetsDr = MoneyUtils.add(totalAssetsDr, dr);
                    totalLiabilitiesCr = MoneyUtils.add(totalLiabilitiesCr, cr);
                    rows.add(new ReportRow(
                            rs.getString("name"),
                            rs.getString("group_name"),
                            dr, cr,
                            rs.getLong("id"),
                            DrillDownTarget.LEDGER_STATEMENT
                    ));
                }
            }

            if (!MoneyUtils.isZero(netProfit)) {
                if (netProfit.signum() > 0) {
                    totalLiabilitiesCr = MoneyUtils.add(totalLiabilitiesCr, netProfit);
                    rows.add(new ReportRow("Profit & Loss A/c (Net Profit)", "Reserves & Surplus",
                            MoneyUtils.ZERO, netProfit, null, null));
                } else {
                    BigDecimal loss = netProfit.abs();
                    totalAssetsDr = MoneyUtils.add(totalAssetsDr, loss);
                    rows.add(new ReportRow("Profit & Loss A/c (Net Loss)", "Misc. Expenses (ASSET)",
                            loss, MoneyUtils.ZERO, null, null));
                }
            }

            return new ReportResult(
                    ReportType.BALANCE_SHEET,
                    "Balance Sheet",
                    "As at " + filter.toDate(),
                    rows,
                    totalAssetsDr,
                    totalLiabilitiesCr,
                    "Assets (Dr): ₹ " + IndianCurrencyFormatter.format(totalAssetsDr)
                            + "  |  Liabilities (Cr): ₹ " + IndianCurrencyFormatter.format(totalLiabilitiesCr)
            );
        });
    }
}
