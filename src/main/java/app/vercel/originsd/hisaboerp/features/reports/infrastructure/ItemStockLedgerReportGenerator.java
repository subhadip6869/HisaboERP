package app.vercel.originsd.hisaboerp.features.reports.infrastructure;

import app.vercel.originsd.hisaboerp.core.accounting.IndianCurrencyFormatter;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
import app.vercel.originsd.hisaboerp.core.database.TransactionManager;
import app.vercel.originsd.hisaboerp.features.inventory.domain.InventoryValuationService.ValuationResult;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockItem;
import app.vercel.originsd.hisaboerp.features.inventory.domain.StockItemRepository;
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
 * Generates chronological Item Stock Ledger showing Opening Stock and all POSTED
 * Inward/Outward voucher movements for a Stock Item, with Enter drill-down to Vouchers.
 */
public final class ItemStockLedgerReportGenerator implements FinancialReportGenerator {

    private final StockItemRepository stockItemRepository;
    private final TransactionManager transactionManager;

    public ItemStockLedgerReportGenerator(
            StockItemRepository stockItemRepository,
            TransactionManager transactionManager
    ) {
        this.stockItemRepository = Objects.requireNonNull(stockItemRepository);
        this.transactionManager = Objects.requireNonNull(transactionManager);
    }

    @Override
    public ReportType getType() {
        return ReportType.ITEM_STOCK_LEDGER;
    }

    @Override
    public ReportResult generate(ReportFilter filter) {
        List<StockItem> allItems = stockItemRepository.findAllActiveItems();
        if (allItems.isEmpty()) {
            return new ReportResult(ReportType.ITEM_STOCK_LEDGER, "Item Stock Ledger", "",
                    List.of(), MoneyUtils.ZERO, MoneyUtils.ZERO, "No stock items found.");
        }
        StockItem item = filter.ledgerId() != null
                ? stockItemRepository.findItemById(filter.ledgerId()).orElse(allItems.getFirst())
                : allItems.getFirst();

        ValuationResult val = stockItemRepository.evaluateStockItem(item.id(), filter.fromDate(), filter.toDate());

        String sql = """
                SELECT v.id AS voucher_id, v.voucher_date, v.voucher_type_code, v.voucher_number,
                       vie.movement_type, vie.quantity, vie.rate, vie.amount
                FROM voucher_inventory_entries vie
                JOIN vouchers v ON v.id = vie.voucher_id
                WHERE vie.stock_item_id = ?
                  AND v.status = 'POSTED'
                  AND v.is_optional = 0
                  AND v.voucher_date >= ? AND v.voucher_date <= ?
                ORDER BY v.voucher_date, v.id, vie.line_no
                """;

        return transactionManager.executeReadOnly(conn -> {
            List<ReportRow> rows = new ArrayList<>();
            BigDecimal totalIn = val.openingQty();
            BigDecimal totalOut = MoneyUtils.ZERO;

            if (!MoneyUtils.isZero(val.openingQty())) {
                rows.add(new ReportRow(
                        "Opening Stock",
                        "Value: ₹ " + IndianCurrencyFormatter.format(val.openingValue()),
                        val.openingQty(),
                        MoneyUtils.ZERO,
                        null,
                        null
                ));
            }

            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setLong(1, item.id());
                ps.setString(2, filter.fromDate().toString());
                ps.setString(3, filter.toDate().toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        boolean isIn = "IN".equalsIgnoreCase(rs.getString("movement_type"));
                        BigDecimal qty = MoneyUtils.of(rs.getString("quantity"));
                        BigDecimal rate = MoneyUtils.of(rs.getString("rate"));
                        BigDecimal amt = MoneyUtils.of(rs.getString("amount"));

                        BigDecimal inQ = isIn ? qty : MoneyUtils.ZERO;
                        BigDecimal outQ = isIn ? MoneyUtils.ZERO : qty;
                        totalIn = MoneyUtils.add(totalIn, inQ);
                        totalOut = MoneyUtils.add(totalOut, outQ);

                        String particulars = rs.getString("voucher_date") + "  #" + rs.getString("voucher_number");
                        String details = rs.getString("voucher_type_code")
                                + " | Rate: ₹ " + IndianCurrencyFormatter.format(rate)
                                + " | Val: ₹ " + IndianCurrencyFormatter.format(amt);
                        rows.add(new ReportRow(
                                particulars,
                                details,
                                inQ,
                                outQ,
                                rs.getLong("voucher_id"),
                                DrillDownTarget.VOUCHER
                        ));
                    }
                }
            }

            return new ReportResult(
                    ReportType.ITEM_STOCK_LEDGER,
                    "Stock Ledger: " + item.name() + " (" + item.unitSymbol() + ")",
                    filter.fromDate() + " to " + filter.toDate(),
                    rows,
                    totalIn,
                    totalOut,
                    "Closing Qty: " + MoneyUtils.scaleDisplay(val.closingQty()) + " " + item.unitSymbol()
                            + "  |  Avg Cost: ₹ " + IndianCurrencyFormatter.format(val.weightedAvgCost())
                            + "  |  Closing Value: ₹ " + IndianCurrencyFormatter.format(val.closingValue())
            );
        });
    }
}
