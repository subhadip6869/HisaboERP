package app.vercel.originsd.hisaboerp.features.accounts.domain;

import app.vercel.originsd.hisaboerp.core.accounting.DrCr;

/**
 * Fundamental accounting nature of an Account Group.
 */
public enum AccountNature {
    ASSET(DrCr.DR, "Asset"),
    LIABILITY(DrCr.CR, "Liability"),
    INCOME(DrCr.CR, "Income"),
    EXPENSE(DrCr.DR, "Expense");

    private final DrCr normalBalance;
    private final String displayName;

    AccountNature(DrCr normalBalance, String displayName) {
        this.normalBalance = normalBalance;
        this.displayName = displayName;
    }

    public DrCr getNormalBalance() {
        return normalBalance;
    }

    public String getDisplayName() {
        return displayName;
    }
}
