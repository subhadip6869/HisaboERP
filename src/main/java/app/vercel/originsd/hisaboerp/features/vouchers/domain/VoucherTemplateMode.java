package app.vercel.originsd.hisaboerp.features.vouchers.domain;

/**
 * Specialized workspace body modes loaded dynamically inside VoucherShell.fxml
 * via {@code VoucherTemplateFactory} and {@link VoucherTemplateStrategy}.
 */
public enum VoucherTemplateMode {
    CASH_BANK_SINGLE_ENTRY(
            "Express Single-Entry",
            "/app/vercel/originsd/hisaboerp/features/vouchers/templates/CashBankVoucherBody.fxml"
    ),
    DOUBLE_ENTRY(
            "Double-Entry (As Voucher)",
            "/app/vercel/originsd/hisaboerp/features/vouchers/templates/DoubleEntryVoucherBody.fxml"
    ),
    ITEM_INVOICE(
            "Item Invoice",
            "/app/vercel/originsd/hisaboerp/features/vouchers/templates/ItemInvoiceVoucherBody.fxml"
    ),
    ACCOUNTING_INVOICE(
            "Accounting Invoice",
            "/app/vercel/originsd/hisaboerp/features/vouchers/templates/AccountingInvoiceVoucherBody.fxml"
    ),
    STOCK_JOURNAL(
            "Stock Journal",
            "/app/vercel/originsd/hisaboerp/features/vouchers/templates/StockJournalVoucherBody.fxml"
    );

    private final String displayName;
    private final String fxmlResourcePath;

    VoucherTemplateMode(String displayName, String fxmlResourcePath) {
        this.displayName = displayName;
        this.fxmlResourcePath = fxmlResourcePath;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getFxmlResourcePath() {
        return fxmlResourcePath;
    }

    public static VoucherTemplateMode fromString(String raw, VoucherTemplateMode fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return VoucherTemplateMode.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }
}
