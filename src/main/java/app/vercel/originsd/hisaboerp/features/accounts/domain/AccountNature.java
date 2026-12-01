package app.vercel.originsd.hisaboerp.features.accounts.domain;

import app.vercel.originsd.hisaboerp.core.accounting.DrCr;

/**
 * Fundamental accounting nature of an Account Group.
 */
public enum AccountNature {
    ASSET(DrCr.DR),
    LIABILITY(DrCr.CR),
    INCOME(DrCr.CR),
    EXPENSE(DrCr.DR);

    private final DrCr normalBalance;

    AccountNature(DrCr normalBalance) {
        this.normalBalance = normalBalance;
    }

    public DrCr getNormalBalance() {
        return normalBalance;
    }
}
