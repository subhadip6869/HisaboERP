package app.vercel.originsd.hisaboerp.core.navigation;

import app.vercel.originsd.hisaboerp.features.accounts.domain.VoucherParentType;

/**
 * Canonical routes for HisaboERP's single-screen workspace.
 * Serves as the single source of truth for left-rail highlighting and breadcrumbs.
 */
public enum AppRoute {
    OVERVIEW("Overview"),
    ACCOUNTS("Accounts & Ledgers"),
    INVENTORY("Inventory & HSN"),
    CONTRA("Contra (F4)"),
    PAYMENT("Payment (F5)"),
    RECEIPT("Receipt (F6)"),
    JOURNAL("Journal (F7)"),
    SALES("Sales (F8)"),
    PURCHASE("Purchase (F9)"),
    CREDIT_NOTE("Credit Note (Ctrl+F8)"),
    DEBIT_NOTE("Debit Note (Ctrl+F9)"),
    STOCK_JOURNAL("Stock Journal (Alt+F7)"),
    GST_RETURNS("GST Returns"),
    REPORTS("Financial Reports"),
    BANKING("Banking & BRS"),
    COMPANY("Company & Backup"),
    SETTINGS("Settings"),
    DATA_EXCHANGE("XML Migration & Guide"),
    SEARCH("Search");

    private final String title;

    AppRoute(String title) {
        this.title = title;
    }

    public String getTitle() {
        return title;
    }

    public static AppRoute forVoucherType(VoucherParentType type) {
        return switch (type) {
            case CONTRA -> CONTRA;
            case PAYMENT -> PAYMENT;
            case RECEIPT -> RECEIPT;
            case JOURNAL -> JOURNAL;
            case SALES -> SALES;
            case PURCHASE -> PURCHASE;
            case CREDIT_NOTE -> CREDIT_NOTE;
            case DEBIT_NOTE -> DEBIT_NOTE;
            case STOCK_JOURNAL -> STOCK_JOURNAL;
        };
    }
}
