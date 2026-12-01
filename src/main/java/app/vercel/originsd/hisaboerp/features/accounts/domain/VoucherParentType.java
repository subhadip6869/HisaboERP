package app.vercel.originsd.hisaboerp.features.accounts.domain;

/**
 * Built-in voucher parent categories matching the V1 schema.
 */
public enum VoucherParentType {
    CONTRA("Contra", "F4"),
    PAYMENT("Payment", "F5"),
    RECEIPT("Receipt", "F6"),
    JOURNAL("Journal", "F7"),
    SALES("Sales", "F8"),
    PURCHASE("Purchase", "F9"),
    CREDIT_NOTE("Credit Note", "Ctrl+F8"),
    DEBIT_NOTE("Debit Note", "Ctrl+F9"),
    STOCK_JOURNAL("Stock Journal", "Alt+F7");

    private final String displayName;
    private final String shortcut;

    VoucherParentType(String displayName, String shortcut) {
        this.displayName = displayName;
        this.shortcut = shortcut;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getShortcut() {
        return shortcut;
    }
}
