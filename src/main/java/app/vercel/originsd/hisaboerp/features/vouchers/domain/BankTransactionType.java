package app.vercel.originsd.hisaboerp.features.vouchers.domain;

/**
 * Banking transaction modes captured in Contra, Payment, and Receipt vouchers.
 */
public enum BankTransactionType {
    CASH_DEPOSIT("Cash Deposit"),
    CASH_WITHDRAWAL("Cash Withdrawal"),
    CHEQUE("Cheque"),
    NEFT("NEFT"),
    RTGS("RTGS"),
    IMPS("IMPS"),
    UPI("UPI"),
    CARD("Card"),
    OTHER("Others");

    private final String displayName;

    BankTransactionType(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
