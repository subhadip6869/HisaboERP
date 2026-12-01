package app.vercel.originsd.hisaboerp.core.accounting;

/**
 * Represents Debit or Credit side of a double-entry accounting line or ledger balance.
 */
public enum DrCr {
    DR("Dr"),
    CR("Cr");

    private final String label;

    DrCr(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public DrCr opposite() {
        return this == DR ? CR : DR;
    }
}
