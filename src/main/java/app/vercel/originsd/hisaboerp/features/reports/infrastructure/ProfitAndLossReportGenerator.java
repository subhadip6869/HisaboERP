package app.vercel.originsd.hisaboerp.features.reports.infrastructure;

import app.vercel.originsd.hisaboerp.core.accounting.DrCr;
import app.vercel.originsd.hisaboerp.core.accounting.IndianCurrencyFormatter;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.database.TransactionManager;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockItemRepository;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Generates Profit & Loss Account for the selected period from posted INCOME and EXPENSE voucher entries,
 * using exact BigDecimal arithmetic and including the Net Profit / Net Loss balancing row.
 */
public final class ProfitAndLossReportGenerator implements FinancialReportGenerator {

    private record LedgerAgg(long id, String name, String groupName, BigDecimal drSum, BigDecimal crSum) {
    }

    private final TransactionManager transactionManager;
    private final StockItemRepository stockItemRepository;

    public ProfitAndLossReportGenerator(TransactionManager transactionManager) {
        this(transactionManager, new SqliteStockItemRepository(transactionManager));
    }

    public ProfitAndLossReportGenerator(TransactionManager transactionManager, StockItemRepository stockItemRepository) {
        this.transactionManager = Objects.requireNonNull(transactionManager);
        this.stockItemRepository = Objects.requireNonNull(stockItemRepository);
    }

    @Override
    public ReportType getType() {
        return ReportType.PROFIT_AND_LOSS;
    }

    @Override
    public ReportResult generate(ReportFilter filter) {
        List<LedgerAgg> aggregates = loadPeriodAggregates(filter);
        List<ReportRow> rows = new ArrayList<>();
        BigDecimal totalExpenses = MoneyUtils.ZERO;
        BigDecimal totalIncomes = MoneyUtils.ZERO;

        boolean integrateStock = shouldIntegrateInventory();
        BigDecimal openingStock = integrateStock ? stockItemRepository.computeTotalOpeningStockValue() : MoneyUtils.ZERO;
        if (MoneyUtils.isPositive(openingStock)) {
            totalExpenses = MoneyUtils.add(totalExpenses, openingStock);
            rows.add(new ReportRow(
                    "Opening Stock",
                    "Trading Account (Inventory)",
                    openingStock,
                    MoneyUtils.ZERO,
                    null,
                    null
            ));
        }

        for (LedgerAgg agg : aggregates) {
            BigDecimal netSigned = MoneyUtils.subtract(agg.drSum(), agg.crSum());
            if (MoneyUtils.isZero(netSigned)) {
                continue;
            }
            BigDecimal dr = netSigned.signum() > 0 ? netSigned : MoneyUtils.ZERO;
            BigDecimal cr = netSigned.signum() < 0 ? netSigned.abs() : MoneyUtils.ZERO;
            totalExpenses = MoneyUtils.add(totalExpenses, dr);
            totalIncomes = MoneyUtils.add(totalIncomes, cr);
            rows.add(new ReportRow(
                    agg.name(),
                    agg.groupName(),
                    dr,
                    cr,
                    agg.id(),
                    DrillDownTarget.LEDGER_STATEMENT
            ));
        }

        BigDecimal closingStock = integrateStock ? stockItemRepository.computeTotalClosingStockValue(filter.toDate()) : MoneyUtils.ZERO;
        if (MoneyUtils.isPositive(closingStock)) {
            totalIncomes = MoneyUtils.add(totalIncomes, closingStock);
            rows.add(new ReportRow(
                    "Closing Stock",
                    "Trading Account (Inventory)",
                    MoneyUtils.ZERO,
                    closingStock,
                    null,
                    null
            ));
        }

        BigDecimal netProfit = MoneyUtils.subtract(totalIncomes, totalExpenses);
        BigDecimal balancedTotalDr = totalExpenses;
        BigDecimal balancedTotalCr = totalIncomes;

        if (!MoneyUtils.isZero(netProfit)) {
            if (netProfit.signum() > 0) {
                balancedTotalDr = MoneyUtils.add(balancedTotalDr, netProfit);
                rows.add(new ReportRow(
                        "Net Profit",
                        "Transferred to Capital / Reserves",
                        netProfit,
                        MoneyUtils.ZERO,
                        null,
                        null
                ));
            } else {
                BigDecimal netLoss = netProfit.abs();
                balancedTotalCr = MoneyUtils.add(balancedTotalCr, netLoss);
                rows.add(new ReportRow(
                        "Net Loss",
                        "Transferred to Capital / Reserves",
                        MoneyUtils.ZERO,
                        netLoss,
                        null,
                        null
                ));
            }
        }

        String note = netProfit.signum() >= 0
                ? "Net Profit: ₹ " + IndianCurrencyFormatter.format(netProfit)
                : "Net Loss: ₹ " + IndianCurrencyFormatter.format(netProfit.abs());

        return new ReportResult(
                ReportType.PROFIT_AND_LOSS,
                "Profit & Loss Account",
                filter.fromDate() + " to " + filter.toDate(),
                rows,
                balancedTotalDr,
                balancedTotalCr,
                note
        );
    }

    /**
     * Computes exact Net Profit (positive) or Net Loss (negative) for the given period.
     */
    public BigDecimal computeNetProfit(ReportFilter filter) {
        boolean integrateStock = shouldIntegrateInventory();
        BigDecimal totalExpenses = integrateStock ? stockItemRepository.computeTotalOpeningStockValue() : MoneyUtils.ZERO;
        BigDecimal totalIncomes = integrateStock ? stockItemRepository.computeTotalClosingStockValue(filter.toDate()) : MoneyUtils.ZERO;
        for (LedgerAgg agg : loadPeriodAggregates(filter)) {
            BigDecimal netSigned = MoneyUtils.subtract(agg.drSum(), agg.crSum());
            if (netSigned.signum() > 0) {
                totalExpenses = MoneyUtils.add(totalExpenses, netSigned);
            } else if (netSigned.signum() < 0) {
                totalIncomes = MoneyUtils.add(totalIncomes, netSigned.abs());
            }
        }
        return MoneyUtils.subtract(totalIncomes, totalExpenses);
    }

    private boolean shouldIntegrateInventory() {
        return transactionManager.executeReadOnly(conn -> {
            String sql = "SELECT enable_inventory, integrate_accounts_with_inventory FROM company_profile WHERE id = 1";
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt("enable_inventory") == 1 && rs.getInt("integrate_accounts_with_inventory") == 1;
                }
            } catch (Exception ignored) {
                // Default to integrated if profile row not yet present
            }
            return true;
        });
    }

    private List<LedgerAgg> loadPeriodAggregates(ReportFilter filter) {
        String sql = """
                SELECT l.id, l.name, g.name AS group_name,
                       l.opening_balance, l.opening_balance_type,
                       p.entry_type, p.amount
                FROM ledgers l
                JOIN account_groups g ON g.id = l.group_id
                LEFT JOIN (
                    SELECT ve.ledger_id, ve.entry_type, ve.amount
                    FROM voucher_entries ve
                    JOIN vouchers v ON v.id = ve.voucher_id
                    WHERE v.status = 'POSTED' AND v.is_optional = 0
                      AND v.voucher_date >= ? AND v.voucher_date <= ?
                ) p ON p.ledger_id = l.id
                WHERE l.is_active = 1 AND g.nature IN ('INCOME', 'EXPENSE')
                ORDER BY g.nature DESC, g.sort_order, l.name
                """;
        return transactionManager.executeReadOnly(conn -> {
            Map<Long, LedgerAgg> map = new LinkedHashMap<>();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, filter.fromDate().toString());
                ps.setString(2, filter.toDate().toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        long id = rs.getLong("id");
                        LedgerAgg current = map.get(id);
                        if (current == null) {
                            BigDecimal ob = MoneyUtils.of(rs.getString("opening_balance"));
                            DrCr obType = DrCr.valueOf(rs.getString("opening_balance_type"));
                            BigDecimal initDr = obType == DrCr.DR ? ob : MoneyUtils.ZERO;
                            BigDecimal initCr = obType == DrCr.CR ? ob : MoneyUtils.ZERO;
                            current = new LedgerAgg(id, rs.getString("name"), rs.getString("group_name"), initDr, initCr);
                        }
                        String entryTypeRaw = rs.getString("entry_type");
                        String amountRaw = rs.getString("amount");
                        if (entryTypeRaw != null && amountRaw != null) {
                            BigDecimal amt = MoneyUtils.of(amountRaw);
                            if (DrCr.valueOf(entryTypeRaw) == DrCr.DR) {
                                current = new LedgerAgg(current.id(), current.name(), current.groupName(),
                                        MoneyUtils.add(current.drSum(), amt), current.crSum());
                            } else {
                                current = new LedgerAgg(current.id(), current.name(), current.groupName(),
                                        current.drSum(), MoneyUtils.add(current.crSum(), amt));
                            }
                        }
                        map.put(id, current);
                    }
                }
            }
            return new ArrayList<>(map.values());
        });
    }
}
