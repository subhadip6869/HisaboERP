package app.vercel.originsd.hisaboerp.features.vouchers.domain;

/**
 * GST-compliant reasons for issuing Credit Notes (Ctrl+F8) and Debit Notes (Ctrl+F9).
 */
public enum NoteReason {
    SALES_PURCHASE_RETURN("01 - Sales / Purchase Return"),
    POST_SALE_DISCOUNT("02 - Post Sale Discount"),
    RATE_DIFFERENCE("03 - Rate Difference"),
    DEFICIENCY_IN_SERVICE("04 - Deficiency in Service"),
    CORRECTION_IN_INVOICE("05 - Correction in Invoice"),
    OTHERS("07 - Others");

    private final String displayName;

    NoteReason(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
