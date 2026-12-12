package app.vercel.originsd.hisaboerp.features.vouchers.domain;

/**
 * Voucher data entry mode controlling layout and auto-balancing behavior.
 */
public enum VoucherEntryMode {
    SINGLE_ENTRY("Express Single-Entry"),
    DOUBLE_ENTRY("Smart Double-Entry");

    private final String displayName;

    VoucherEntryMode(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    public VoucherEntryMode toggle() {
        return this == SINGLE_ENTRY ? DOUBLE_ENTRY : SINGLE_ENTRY;
    }
}
