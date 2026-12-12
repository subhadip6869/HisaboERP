package app.vercel.originsd.hisaboerp.features.reports.infrastructure;

import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.IndianCurrencyFormatter;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.database.TransactionManager;
import app.vercel.originsd.hisaboerp.features.accounts.domain.OpeningBalanceReconciler;
import app.vercel.originsd.hisaboerp.features.accounts.domain.OpeningBalanceReconciler.OpeningBalanceEntry;
import app.vercel.originsd.hisaboerp.features.accounts.domain.OpeningBalanceReconciler.OpeningBalanceSummary;
import app.vercel.originsd.hisaboerp.features.inventory.infrastructure.SqliteStockItemRepository;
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
 * Generates Balance Sheet aggregating ASSET and LIABILITY groups plus Net Profit/Loss
 * and any non-zero Difference in Opening Balances.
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
        String bsSql = """
                SELECT l.id, l.name, g.name AS group_name, g.nature, l.current_balance, l.current_balance_type
                FROM ledgers l
                JOIN account_groups g ON g.id = l.group_id
                WHERE l.is_active = 1 AND g.nature IN ('ASSET', 'LIABILITY')
                ORDER BY g.nature, g.sort_order, l.name
                """;
        String openingSql = """
                SELECT opening_balance, opening_balance_type
                FROM ledgers
                WHERE is_active = 1
                """;
        BigDecimal netProfit = pnlGenerator.computeNetProfit(filter);

        return transactionManager.executeReadOnly(conn -> {
            List<ReportRow> rows = new ArrayList<>();
            BigDecimal totalAssetsDr = MoneyUtils.ZERO;
            BigDecimal totalLiabilitiesCr = MoneyUtils.ZERO;

            try (PreparedStatement ps = conn.prepareStatement(bsSql);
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

            boolean integrateStock = true;
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT enable_inventory, integrate_accounts_with_inventory FROM company_profile WHERE id = 1");
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    integrateStock = rs.getInt("enable_inventory") == 1
                            && rs.getInt("integrate_accounts_with_inventory") == 1;
                }
            } catch (Exception ignored) {
                // Default true
            }
            BigDecimal closingStockValue = integrateStock
                    ? new SqliteStockItemRepository(transactionManager).computeTotalClosingStockValue(filter.toDate())
                    : MoneyUtils.ZERO;
            if (MoneyUtils.isPositive(closingStockValue)) {
                totalAssetsDr = MoneyUtils.add(totalAssetsDr, closingStockValue);
                rows.add(new ReportRow(
                        "Closing Stock",
                        "Current Assets (Inventory)",
                        closingStockValue,
                        MoneyUtils.ZERO,
                        null,
                        null
                ));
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

            List<OpeningBalanceEntry> openingEntries = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(openingSql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    openingEntries.add(new OpeningBalanceEntry(
                            MoneyUtils.of(rs.getString("opening_balance")),
                            DrCr.valueOf(rs.getString("opening_balance_type"))
                    ));
                }
            }
            OpeningBalanceSummary openingSummary = OpeningBalanceReconciler.reconcileEntries(openingEntries);
            if (!openingSummary.isBalanced()) {
                BigDecimal diffMag = openingSummary.netDifference();
                if (openingSummary.balancingSide() == DrCr.DR) {
                    totalAssetsDr = MoneyUtils.add(totalAssetsDr, diffMag);
                    rows.add(new ReportRow(
                            "Difference in Opening Balances",
                            "Opening Balance Adjustment",
                            diffMag,
                            MoneyUtils.ZERO,
                            null,
                            null
                    ));
                } else {
                    totalLiabilitiesCr = MoneyUtils.add(totalLiabilitiesCr, diffMag);
                    rows.add(new ReportRow(
                            "Difference in Opening Balances",
                            "Opening Balance Adjustment",
                            MoneyUtils.ZERO,
                            diffMag,
                            null,
                            null
                    ));
                }
            }

            String summaryNote = "Assets (Dr): ₹ " + IndianCurrencyFormatter.format(totalAssetsDr)
                    + "  |  Liabilities (Cr): ₹ " + IndianCurrencyFormatter.format(totalLiabilitiesCr);
            if (!openingSummary.isBalanced()) {
                summaryNote += "  |  Diff in Opening Balances: ₹ "
                        + IndianCurrencyFormatter.format(openingSummary.netDifference());
            }

            return new ReportResult(
                    ReportType.BALANCE_SHEET,
                    "Balance Sheet",
                    "As at " + filter.toDate(),
                    rows,
                    totalAssetsDr,
                    totalLiabilitiesCr,
                    summaryNote
            );
        });
    }
}
