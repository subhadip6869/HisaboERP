package app.vercel.originsd.hisaboerp.features.reports.domain;

/**
 * Supported financial & statutory report types.
 */
public enum ReportType {
    TRIAL_BALANCE("Trial Balance"),
    BALANCE_SHEET("Balance Sheet"),
    PROFIT_AND_LOSS("Profit & Loss A/c"),
    DAY_BOOK("Day Book"),
    LEDGER_STATEMENT("Ledger Statement"),
    GSTR_1("GSTR-1 (Outward Supplies)"),
    GSTR_3B("GSTR-3B (Tax Summary)");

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
