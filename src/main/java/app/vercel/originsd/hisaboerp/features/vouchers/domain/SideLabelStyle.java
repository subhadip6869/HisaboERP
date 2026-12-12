package app.vercel.originsd.hisaboerp.features.vouchers.domain;

import app.vercel.originsd.hisaboerp.core.accounting.DrCr;

/**
 * Display style for Debit / Credit indicators in Smart Double-Entry mode.
 */
public enum SideLabelStyle {
    DR_CR("Dr / Cr", "Dr", "Cr"),
    BY_TO("By / To", "By", "To");

    private final String displayName;
    private final String debitLabel;
    private final String creditLabel;

    SideLabelStyle(String displayName, String debitLabel, String creditLabel) {
        this.displayName = displayName;
        this.debitLabel = debitLabel;
        this.creditLabel = creditLabel;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getDebitLabel() {
        return debitLabel;
    }

    public String getCreditLabel() {
        return creditLabel;
    }

    public String format(DrCr side) {
        if (side == null) {
            return "";
        }
        return side == DrCr.DR ? debitLabel : creditLabel;
    }

    public SideLabelStyle toggle() {
        return this == DR_CR ? BY_TO : DR_CR;
    }
}
