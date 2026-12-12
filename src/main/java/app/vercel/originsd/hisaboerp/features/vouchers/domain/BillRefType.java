package app.vercel.originsd.hisaboerp.features.vouchers.domain;

/**
 * Tally-style bill-by-bill reference types for party receivable/payable tracking.
 */
public enum BillRefType {
    NEW_REF("New Ref"),
    AGAINST_REF("Agst Ref"),
    ADVANCE("Advance"),
    ON_ACCOUNT("On Account");

    private final String label;

    BillRefType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
