package app.vercel.originsd.hisaboerp.features.reports.domain;

/**
 * Supported financial, inventory, &amp; statutory report types.
 */
public enum ReportType {
    TRIAL_BALANCE("Trial Balance"),
    BALANCE_SHEET("Balance Sheet"),
    PROFIT_AND_LOSS("Profit & Loss A/c"),
    DAY_BOOK("Day Book"),
    LEDGER_STATEMENT("Ledger Statement"),
    COST_CENTRE_SUMMARY("Cost Centre Summary"),
    BILLS_RECEIVABLE_AGEING("Bills Receivable Ageing"),
    BILLS_PAYABLE_AGEING("Bills Payable Ageing"),
    STOCK_SUMMARY("Stock Summary"),
    ITEM_STOCK_LEDGER("Item Stock Ledger"),
    GSTR_1("GSTR-1 (Outward Supplies)"),
    GSTR1_HSN_SUMMARY("GSTR-1 HSN/SAC Summary"),
    GSTR_3B("GSTR-3B (Tax Summary)"),
    TDS_PAYABLE_SUMMARY("TDS Payable & Challan Summary");

    private final String title;

    ReportType(String title) {
        this.title = title;
    }

    public String getTitle() {
        return title;
    }

    @Override
    public String toString() {
        return title;
    }
}
