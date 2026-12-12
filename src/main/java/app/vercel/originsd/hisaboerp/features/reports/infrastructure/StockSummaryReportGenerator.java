package app.vercel.originsd.hisaboerp.features.reports.infrastructure;

import app.vercel.originsd.hisaboerp.core.accounting.IndianCurrencyFormatter;
import app.vercel.originsd.hisaboerp.core.accounting.MoneyUtils;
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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Generates Stock Summary (Group &amp; Item-wise Opening, Inwards, Outwards, Closing Qty,
 * Weighted Average Rate &amp; Valuation) with Enter drill-down to {@link ItemStockLedgerReportGenerator}.
 */
public final class StockSummaryReportGenerator implements FinancialReportGenerator {

    private final StockItemRepository stockItemRepository;

    public StockSummaryReportGenerator(StockItemRepository stockItemRepository) {
        this.stockItemRepository = Objects.requireNonNull(stockItemRepository);
    }

    @Override
    public ReportType getType() {
        return ReportType.STOCK_SUMMARY;
    }

    @Override
    public ReportResult generate(ReportFilter filter) {
        List<StockItem> goods = stockItemRepository.findAllActiveItems().stream()
                .filter(i -> !i.isService())
                .sorted(Comparator
                        .comparing((StockItem i) -> i.stockGroupName() == null ? "Primary" : i.stockGroupName())
                        .thenComparing(StockItem::name))
                .toList();

        List<ReportRow> rows = new ArrayList<>();
        BigDecimal totalClosingQty = MoneyUtils.ZERO;
        BigDecimal totalClosingValue = MoneyUtils.ZERO;

        for (StockItem item : goods) {
            ValuationResult val = stockItemRepository.evaluateStockItem(
                    item.id(), filter.fromDate(), filter.toDate());
            String groupLabel = item.stockGroupName() == null ? "Primary" : item.stockGroupName();
            String breakdown = groupLabel
                    + " | Op: " + MoneyUtils.scaleDisplay(val.openingQty())
                    + " | In: " + MoneyUtils.scaleDisplay(val.inwardQty())
                    + " | Out: " + MoneyUtils.scaleDisplay(val.outwardQty())
                    + " | Avg: ₹ " + IndianCurrencyFormatter.format(val.weightedAvgCost());

            totalClosingQty = MoneyUtils.add(totalClosingQty, val.closingQty());
            totalClosingValue = MoneyUtils.add(totalClosingValue, val.closingValue());

            rows.add(new ReportRow(
                    item.name() + " (" + item.unitSymbol() + ")",
                    breakdown,
                    val.closingQty(),
                    val.closingValue(),
                    item.id(),
                    DrillDownTarget.ITEM_STOCK_LEDGER
            ));
        }

        return new ReportResult(
                ReportType.STOCK_SUMMARY,
                "Stock Summary",
                filter.fromDate() + " to " + filter.toDate(),
                rows,
                totalClosingQty,
                totalClosingValue,
                "Items: " + rows.size()
                        + "  |  Total Closing Qty: " + MoneyUtils.scaleDisplay(totalClosingQty)
                        + "  |  Closing Valuation: ₹ " + IndianCurrencyFormatter.format(totalClosingValue)
        );
    }
}
